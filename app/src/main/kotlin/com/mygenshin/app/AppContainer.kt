package com.mygenshin.app

import android.app.Application
import android.content.Context
import com.mygenshin.app.data.OfflineFirstWikiRepository
import com.mygenshin.app.data.RoomBuildPlanRepository
import com.mygenshin.core.database.AppPreferencesStore
import com.mygenshin.core.database.MyGenshinDatabase
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.network.YattaApiClient

class AppContainer(context: Context) {
    private val database: MyGenshinDatabase = MyGenshinDatabase.create(context)
    private val apiClient: YattaApiClient = YattaApiClient()
    val preferencesStore: AppPreferencesStore = AppPreferencesStore(context)

    val wikiRepository: WikiRepository = OfflineFirstWikiRepository(
        wikiDao = database.wikiDao(),
        apiClient = apiClient,
        prefsStore = preferencesStore,
    )

    val buildPlanRepository: BuildPlanRepository = RoomBuildPlanRepository(
        buildPlanDao = database.buildPlanDao(),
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
