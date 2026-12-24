package com.mygenshin.app

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.crossfade
import com.mygenshin.app.data.AiChatRepositoryImpl
import com.mygenshin.app.data.AiConfigRepositoryImpl
import com.mygenshin.app.data.EnkaRepositoryImpl
import com.mygenshin.app.data.GachaRepositoryImpl
import com.mygenshin.app.data.LocalGenshinToolExecutor
import com.mygenshin.app.data.MiyousheAccountRepositoryImpl
import com.mygenshin.app.data.MiyoushePlayerDataRepositoryImpl
import com.mygenshin.app.data.OfflineFirstWikiRepository
import com.mygenshin.app.data.RoomBuildPlanRepository
import com.mygenshin.core.database.AppPreferencesStore
import com.mygenshin.core.database.MyGenshinDatabase
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.network.EnkaApiClient
import com.mygenshin.core.network.MiyousheApiClient
import com.mygenshin.core.network.MiyousheDeviceIdentityStore
import com.mygenshin.core.network.MiyousheDeviceProfile
import com.mygenshin.core.network.OpenAiStreamClient
import com.mygenshin.core.network.YattaApiClient
import com.mygenshin.core.ui.gsPreloadIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class AppContainer(context: Context) {
    val preferencesStore: AppPreferencesStore = AppPreferencesStore(context)

    private val database: MyGenshinDatabase = MyGenshinDatabase.create(context)
    private val yattaApiClient: YattaApiClient = YattaApiClient()
    private val deviceIdentityStore: MiyousheDeviceIdentityStore = object : MiyousheDeviceIdentityStore {
        override suspend fun getOrCreateDeviceId(): String =
            preferencesStore.getOrCreateDeviceId { UUID.randomUUID().toString().lowercase() }

        override suspend fun getCachedDeviceFp(): Pair<String, Long> =
            preferencesStore.getCachedDeviceFp()

        override suspend fun saveDeviceFp(fp: String, updatedAtMillis: Long) =
            preferencesStore.saveDeviceFp(fp, updatedAtMillis)

        override fun deviceProfile(): MiyousheDeviceProfile = MiyousheDeviceProfile(
            model = Build.MODEL.orEmpty().ifBlank { "Android" },
            brand = Build.BRAND.orEmpty().ifBlank { "Android" },
            manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" },
            productName = Build.PRODUCT.orEmpty().ifBlank { "Android" },
            hardware = Build.HARDWARE.orEmpty().ifBlank { "qcom" },
            board = Build.BOARD.orEmpty().ifBlank { "android" },
            osVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "14" },
            sdkVersion = Build.VERSION.SDK_INT.toString(),
            display = Build.DISPLAY.orEmpty().ifBlank { "release-keys" },
        )
    }
    private val miyousheApiClient: MiyousheApiClient = MiyousheApiClient(
        deviceIdentityStore = deviceIdentityStore,
    )
    private val openAiStreamClient: OpenAiStreamClient = OpenAiStreamClient()
    private val enkaApiClient: EnkaApiClient = EnkaApiClient()
    private val credentialStore: SecureCredentialStore = SecureCredentialStore(context)

    val wikiRepository: WikiRepository = OfflineFirstWikiRepository(
        wikiDao = database.wikiDao(),
        apiClient = yattaApiClient,
        prefsStore = preferencesStore,
    )

    val buildPlanRepository: BuildPlanRepository = RoomBuildPlanRepository(
        buildPlanDao = database.buildPlanDao(),
    )

    val accountRepository: AccountRepository = MiyousheAccountRepositoryImpl(
        accountDao = database.accountDao(),
        credentialStore = credentialStore,
        apiClient = miyousheApiClient,
    )

    val playerDataRepository: PlayerDataRepository = MiyoushePlayerDataRepositoryImpl(
        accountDao = database.accountDao(),
        playerCacheDao = database.playerCacheDao(),
        credentialStore = credentialStore,
        apiClient = miyousheApiClient,
    )

    private val toolExecutor = LocalGenshinToolExecutor(
        accountDao = database.accountDao(),
        playerCacheDao = database.playerCacheDao(),
        wikiDao = database.wikiDao(),
        buildPlanDao = database.buildPlanDao(),
    )

    val aiConfigRepository: AiConfigRepository = AiConfigRepositoryImpl(
        aiDao = database.aiDao(),
        credentialStore = credentialStore,
    )

    val aiChatRepository: AiChatRepository = AiChatRepositoryImpl(
        aiDao = database.aiDao(),
        credentialStore = credentialStore,
        streamClient = openAiStreamClient,
        toolExecutor = toolExecutor,
    )

    val gachaRepository: GachaRepository = GachaRepositoryImpl(
        gachaDao = database.gachaDao(),
    )

    val enkaRepository: EnkaRepository = EnkaRepositoryImpl(
        enkaDao = database.enkaDao(),
        wikiDao = database.wikiDao(),
        apiClient = enkaApiClient,
    )

    fun startWarmPreload(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            // 1. Warm live CN event calendar + banner images immediately
            launch {
                wikiRepository.fetchGameEvents(forceRefresh = false).onSuccess { events ->
                    gsPreloadIcons(
                        context = context,
                        icons = events.take(6).map { it.bannerUrl },
                    )
                }
            }
            // 2. Ensure wiki metadata is synced, then preload high-frequency icons into disk/memory cache
            launch {
                wikiRepository.syncMetadataIfEmpty()
                val chars = runCatching { wikiRepository.observeCharacters().first() }.getOrDefault(emptyList())
                val weapons = runCatching { wikiRepository.observeWeapons().first() }.getOrDefault(emptyList())
                val artifacts = runCatching { wikiRepository.observeArtifacts().first() }.getOrDefault(emptyList())
                val materials = runCatching { wikiRepository.observeMaterials().first() }.getOrDefault(emptyList())
                val domains = runCatching { wikiRepository.observeAllDailyDomains().first() }.getOrDefault(emptyList())
                val domainMatIds = domains.flatMap { it.rewardMaterialIds }.toSet()
                val matById = materials.associateBy { it.id }

                val preloadList = buildList {
                    domainMatIds.mapNotNull { matById[it]?.icon }.take(36).forEach { add(it) }
                    chars.take(24).forEach { add(it.icon) }
                    weapons.take(18).forEach { add(it.icon) }
                    artifacts.take(18).forEach { add(it.icon) }
                }
                gsPreloadIcons(context, preloadList)
            }
            // 3. Preload active account's owned Box character icons if already cached
            launch {
                val active = runCatching { accountRepository.observeActiveAccount().first() }.getOrNull()
                if (active != null) {
                    val owned = runCatching {
                        playerDataRepository.observeOwnedCharacters(active.activeGameUid).first()
                    }.getOrDefault(emptyList())
                    gsPreloadIcons(context, owned.take(30).map { it.icon })
                }
            }
        }
    }
}

class MyGenshinApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.startWarmPreload(this, appScope)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { YattaApiClient.defaultOkHttpClient() }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(160)
            .build()
    }
}
