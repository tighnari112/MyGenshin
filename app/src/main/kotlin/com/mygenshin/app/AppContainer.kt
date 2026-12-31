package com.mygenshin.app

import android.app.Application
import android.content.Context
import android.os.Build
import android.provider.Settings
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import com.mygenshin.app.data.AiChatRepositoryImpl
import com.mygenshin.app.data.AiConfigRepositoryImpl
import com.mygenshin.app.data.AppBackupManager
import com.mygenshin.app.data.AppGenUiActionDispatcher
import com.mygenshin.app.data.EnkaRepositoryImpl
import com.mygenshin.app.data.GachaRepositoryImpl
import com.mygenshin.app.data.GenshinPtcToolHost
import com.mygenshin.app.data.LocalGenshinToolExecutor
import com.mygenshin.app.data.MiyousheAccountRepositoryImpl
import com.mygenshin.app.data.MiyoushePlayerDataRepositoryImpl
import com.mygenshin.app.data.OfflineFirstWikiRepository
import com.mygenshin.app.data.PinnedGenUiToolRepositoryImpl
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
import com.mygenshin.core.model.PinnedGenUiToolRepository
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.network.BwikiApiClient
import com.mygenshin.core.network.EnkaApiClient
import com.mygenshin.core.network.GachaAuthKeyClient
import com.mygenshin.core.network.MiyousheApiClient
import com.mygenshin.core.network.MiyousheCommunityClient
import com.mygenshin.core.network.MiyousheDeviceIdentityStore
import com.mygenshin.core.network.MiyousheDeviceProfile
import com.mygenshin.core.network.OpenAiStreamClient
import com.mygenshin.core.network.SnapMetadataApiClient
import com.mygenshin.core.network.YattaApiClient
import com.mygenshin.app.service.AiStreamKeepAliveService
import com.mygenshin.app.worker.GameReminderScheduler
import com.mygenshin.app.worker.MiyousheAutoSignInScheduler
import com.mygenshin.core.ptc.GenUiScriptExecutor
import com.mygenshin.core.ptc.PtcRuntime
import com.mygenshin.core.network.NetworkClients
import com.mygenshin.core.ptc.QuickJsPtcRuntime
import com.mygenshin.core.ptc.QuickJsUiRuntime
import com.mygenshin.core.ui.gsPreloadAllIconsToDisk
import com.mygenshin.core.ui.gsPreloadIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class AppContainer(context: Context) {
    val preferencesStore: AppPreferencesStore = AppPreferencesStore(context)

    private val database: MyGenshinDatabase = MyGenshinDatabase.create(context)
    private val yattaApiClient: YattaApiClient = YattaApiClient()
    private val snapMetadataApiClient: SnapMetadataApiClient = SnapMetadataApiClient()
    private val bwikiApiClient: BwikiApiClient = BwikiApiClient()
    private val miyousheCommunityClient: MiyousheCommunityClient = MiyousheCommunityClient()
    private val deviceIdentityStore: MiyousheDeviceIdentityStore = object : MiyousheDeviceIdentityStore {
        override suspend fun getOrCreateDeviceId(): String =
            preferencesStore.getOrCreateDeviceId {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                    ?.takeIf { it.isNotBlank() && it.any { ch -> ch != '0' } }
                    ?: UUID.randomUUID().toString().replace("-", "").take(16)
            }

        override suspend fun getOrCreateDeviceSeed() = preferencesStore.getOrCreateDeviceSeed()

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
        snapClient = snapMetadataApiClient,
    )

    val buildPlanRepository: BuildPlanRepository = RoomBuildPlanRepository(
        buildPlanDao = database.buildPlanDao(),
    )

    private val authKeyClient = GachaAuthKeyClient()
    private val miyoushePlayerDataRepository = MiyoushePlayerDataRepositoryImpl(
        accountDao = database.accountDao(),
        playerCacheDao = database.playerCacheDao(),
        credentialStore = credentialStore,
        apiClient = miyousheApiClient,
    )
    val playerDataRepository: PlayerDataRepository = miyoushePlayerDataRepository

    val accountRepository: AccountRepository = MiyousheAccountRepositoryImpl(
        authKeyClient = authKeyClient,
        accountDao = database.accountDao(),
        credentialStore = credentialStore,
        apiClient = miyousheApiClient,
        playerCacheDao = database.playerCacheDao(),
        onAccountRemoved = { removedUids ->
            miyoushePlayerDataRepository.clearCachedStateForUids(removedUids)
        },
    )

    val gachaRepository: GachaRepository = GachaRepositoryImpl(
        authKeyClient = authKeyClient,
        gachaDao = database.gachaDao(),
    )

    val pinnedGenUiToolRepository: PinnedGenUiToolRepository = PinnedGenUiToolRepositoryImpl(
        dao = database.pinnedGenUiToolDao(),
    )

    val backupManager: AppBackupManager = AppBackupManager(
        gachaDao = database.gachaDao(),
        buildPlanDao = database.buildPlanDao(),
        aiDao = database.aiDao(),
        pinnedGenUiToolDao = database.pinnedGenUiToolDao(),
        preferencesStore = preferencesStore,
        database = database,
    )

    val enkaRepository: EnkaRepository = EnkaRepositoryImpl(
        enkaDao = database.enkaDao(),
        wikiDao = database.wikiDao(),
        apiClient = enkaApiClient,
    )

    private val toolExecutor = LocalGenshinToolExecutor(
        accountDao = database.accountDao(),
        playerCacheDao = database.playerCacheDao(),
        wikiDao = database.wikiDao(),
        buildPlanDao = database.buildPlanDao(),
        enkaDao = database.enkaDao(),
        gachaDao = database.gachaDao(),
    )

    private val ptcRuntime: PtcRuntime = QuickJsPtcRuntime()
    val genUiScriptExecutor: GenUiScriptExecutor = QuickJsUiRuntime()

    private val ptcToolHost: GenshinPtcToolHost = GenshinPtcToolHost(
        accountDao = database.accountDao(),
        playerCacheDao = database.playerCacheDao(),
        wikiDao = database.wikiDao(),
        buildPlanDao = database.buildPlanDao(),
        gachaDao = database.gachaDao(),
        enkaDao = database.enkaDao(),
        aiDao = database.aiDao(),
        wikiRepository = wikiRepository,
        buildPlanRepository = buildPlanRepository,
        enkaRepository = enkaRepository,
        playerDataRepository = playerDataRepository,
        snapClient = snapMetadataApiClient,
        bwikiClient = bwikiApiClient,
        communityClient = miyousheCommunityClient,
    )

    val aiConfigRepository: AiConfigRepository = AiConfigRepositoryImpl(
        aiDao = database.aiDao(),
        credentialStore = credentialStore,
        streamClient = openAiStreamClient,
    )

    val aiChatRepository: AiChatRepository = AiChatRepositoryImpl(
        aiDao = database.aiDao(),
        credentialStore = credentialStore,
        streamClient = openAiStreamClient,
        toolExecutor = toolExecutor,
        ptcRuntime = ptcRuntime,
        ptcToolHost = ptcToolHost,
        updateKeepAlive = { AiStreamKeepAliveService.startOrUpdate(context, it) },
        stopKeepAlive = { AiStreamKeepAliveService.stop(context) },
    )

    private val appContext: Context = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wikiPreloadLock = Any()
    @Volatile
    private var wikiPreloadJob: Job? = null

    fun startWarmPreload(context: Context = appContext, scope: CoroutineScope = applicationScope) {
        scope.launch(Dispatchers.IO) {
            // 1. Warm live CN event calendar + ALL banner images immediately
            launch {
                wikiRepository.fetchGameEvents(forceRefresh = false).onSuccess { events ->
                    gsPreloadIcons(
                        context = context,
                        icons = events.map { it.bannerUrl },
                    )
                }
            }
            // 2. Preload active account's ALL owned Box character + weapon icons if cached
            launch {
                val active = runCatching { accountRepository.observeActiveAccount().first() }.getOrNull()
                if (active != null) {
                    val owned = runCatching {
                        playerDataRepository.observeOwnedCharacters(active.activeGameUid).first()
                    }.getOrDefault(emptyList())
                    val ownedIcons = buildList {
                        owned.forEach { ch ->
                            add(ch.icon)
                            ch.weapon?.icon?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                    gsPreloadIcons(context, ownedIcons)
                }
            }
            // 3. Ensure wiki metadata is synced, then preload 100% of ALL Wiki icons to persistent disk cache
            launch {
                wikiRepository.syncMetadataIfEmpty()
                preloadAllWikiAssets(context)
            }
            // 4. Keep WorkManager periodic auto sign-in in sync & run due check on cold start
            launch {
                val signPrefs = runCatching { preferencesStore.autoSignInPrefs.first() }.getOrNull()
                if (signPrefs != null) {
                    MiyousheAutoSignInScheduler.syncSchedule(context, signPrefs.enabled)
                    if (signPrefs.enabled) {
                        try {
                            MiyousheAutoSignInScheduler.runIfDue(this@AppContainer, force = false)
                        } catch (_: Throwable) {
                            // Cold-start auto sign-in is best-effort.
                        }
                    }
                }
                val remPrefs = runCatching { preferencesStore.reminderPrefs.first() }.getOrNull()
                if (remPrefs != null) {
                    GameReminderScheduler.syncSchedule(context, remPrefs)
                }
            }
        }
    }

    suspend fun updateReminderPrefs(prefs: com.mygenshin.core.model.GameReminderPrefs) {
        preferencesStore.saveReminderPrefs(prefs)
        GameReminderScheduler.syncSchedule(appContext, prefs)
    }

    suspend fun setAutoSignInEnabled(enabled: Boolean) {
        preferencesStore.setAutoSignInEnabled(enabled)
        MiyousheAutoSignInScheduler.syncSchedule(appContext, enabled)
        if (enabled) {
            applicationScope.launch(Dispatchers.IO) {
                try {
                    MiyousheAutoSignInScheduler.runIfDue(this@AppContainer, force = false)
                } catch (_: Throwable) {
                    // Triggered sign-in is best-effort.
                }
            }
        }
    }

    /**
     * Preloads 100% of all Wiki characters, weapons, artifacts, materials, and daily domain icons
     * into Coil's persistent 512MB disk cache (skipping already-cached entries with zero network cost).
     */
    fun createGenUiActionDispatcher(
        onOpenCharacterDetail: (characterId: String) -> Unit,
        onOpenWeaponDetail: (weaponId: Int) -> Unit,
        onOpenBuildPlans: () -> Unit,
        onOpenGacha: () -> Unit,
        onSendFollowUpPrompt: (prompt: String) -> Unit,
    ): com.mygenshin.core.genui.action.GenUiActionDispatcher = AppGenUiActionDispatcher(
        wikiDao = database.wikiDao(),
        buildPlanDao = database.buildPlanDao(),
        wikiRepository = wikiRepository,
        buildPlanRepository = buildPlanRepository,
        aiChatRepository = aiChatRepository,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onOpenWeaponDetail = onOpenWeaponDetail,
        onOpenBuildPlans = onOpenBuildPlans,
        onOpenGacha = onOpenGacha,
        onSendFollowUpPrompt = onSendFollowUpPrompt,
    )

    fun preloadAllWikiAssets(context: Context = appContext) {
        synchronized(wikiPreloadLock) {
            if (wikiPreloadJob?.isActive == true) return
            wikiPreloadJob = applicationScope.launch(Dispatchers.IO) {
                val chars = runCatching { wikiRepository.observeCharacters().first() }.getOrDefault(emptyList())
                val weapons = runCatching { wikiRepository.observeWeapons().first() }.getOrDefault(emptyList())
                val artifacts = runCatching { wikiRepository.observeArtifacts().first() }.getOrDefault(emptyList())
                val materials = runCatching { wikiRepository.observeMaterials().first() }.getOrDefault(emptyList())
                val domains = runCatching { wikiRepository.observeAllDailyDomains().first() }.getOrDefault(emptyList())
                val domainMatIds = domains.flatMap { it.rewardMaterialIds }.toSet()
                val matById = materials.associateBy { it.id }

                // Tier 1: High-frequency visible items warmed into RAM + Disk first
                val tier1 = buildList {
                    domainMatIds.mapNotNull { matById[it]?.icon }.forEach { add(it) }
                    chars.take(48).forEach { add(it.icon) }
                    weapons.take(32).forEach { add(it.icon) }
                    artifacts.take(24).forEach { add(it.icon) }
                }
                gsPreloadIcons(context, tier1)

                // Tier 2: 100% of entire Wiki catalog persisted to DiskCache with bounded concurrency
                val allWikiIcons = buildList {
                    chars.forEach { add(it.icon) }
                    weapons.forEach { add(it.icon) }
                    artifacts.forEach { add(it.icon) }
                    materials.forEach { add(it.icon) }
                }
                gsPreloadAllIconsToDisk(
                    context = context,
                    icons = allWikiIcons,
                    concurrency = 8,
                )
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

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized && level >= TRIM_MEMORY_UI_HIDDEN) {
            appScope.launch {
                try {
                    container.genUiScriptExecutor.releaseAll()
                } catch (_: Exception) {
                    // Best-effort VM cleanup on memory trim.
                }
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val imageHttpClient = NetworkClients.coilImage
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { imageHttpClient }))
                add(SvgDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(512L * 1024 * 1024)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(160)
            .build()
    }
}
