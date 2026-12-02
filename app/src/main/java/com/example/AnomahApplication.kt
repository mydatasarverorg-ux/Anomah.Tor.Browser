package com.example

import android.app.Application
import com.example.browser.GeckoEngineManager
import com.example.data.local.AnomahDatabase
import com.example.data.local.BrowserRepository
import com.example.data.prefs.UserPreferencesRepository
import com.example.tor.TorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class AnomahApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AnomahDatabase
        private set

    lateinit var repository: BrowserRepository
        private set

    lateinit var torManager: TorManager
        private set

    lateinit var geckoEngineManager: GeckoEngineManager
        private set

    private val _newIdentityEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val newIdentityEvents = _newIdentityEvents.asSharedFlow()

    override fun onCreate() {
        super.onCreate()
        database = AnomahDatabase.getInstance(this)
        val prefsRepo = UserPreferencesRepository(this)
        repository = BrowserRepository(database.anomahDao(), prefsRepo)
        torManager = TorManager(this)
        geckoEngineManager = GeckoEngineManager(this)

        appScope.launch {
            repository.ensureDefaultShortcuts()
        }
    }

    suspend fun requestNewIdentity() {
        torManager.requestNewIdentity()
        geckoEngineManager.clearAllSessionData()
        geckoEngineManager.stopBackgroundMediaService()
        _newIdentityEvents.emit(Unit)
    }
}
