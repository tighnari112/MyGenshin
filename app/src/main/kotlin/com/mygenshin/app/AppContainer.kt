package com.mygenshin.app

import android.app.Application
import android.content.Context
import android.os.Build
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
}

class MyGenshinApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
