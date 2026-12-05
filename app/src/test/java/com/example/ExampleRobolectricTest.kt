package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnomahDatabase
import com.example.data.local.BrowserRepository
import com.example.data.local.DownloadEntity
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Anomah Tor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Anomah Tor", appName)
    }

    @Test
    fun `launcher intent resolves to MainActivity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull(launchIntent)
        assertEquals(MainActivity::class.java.name, launchIntent?.component?.className)
    }

    @Test
    fun `main activity cold starts cleanly`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN))
            .create()
            .start()
            .resume()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun `room repository persists bookmarks, shortcuts, and downloads`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AnomahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = BrowserRepository(db.anomahDao(), UserPreferencesRepository(context))

        repo.ensureDefaultShortcuts()
        val shortcuts = repo.shortcuts.first()
        assertTrue(shortcuts.any { it.url.contains(".onion") })

        repo.toggleBookmark("Tor Check", "https://check.torproject.org")
        val bookmarks = repo.bookmarks.first()
        assertEquals(1, bookmarks.size)
        assertEquals("Tor Check", bookmarks.first().title)

        repo.upsertDownload(
            DownloadEntity(
                id = "dl-1",
                fileName = "report.pdf",
                url = "https://check.torproject.org/report.pdf",
                mimeType = "application/pdf",
                bytesDownloaded = 1024L,
                totalBytes = 2048L,
                status = "COMPLETED",
                savedUri = "content://downloads/1",
                errorMessage = null
            )
        )
        val downloads = repo.downloads.first()
        assertEquals(1, downloads.size)
        assertEquals("report.pdf", downloads.first().fileName)

        repo.removeDownload("dl-1")
        assertTrue(repo.downloads.first().isEmpty())

        db.close()
    }

    @Test
    fun `default preferences keep core shield on and speed-impacting extras off`() {
        val defaults = UserPreferences()
        assertTrue(defaults.trackingShieldEnabled)
        assertTrue(defaults.webrtcLockEnabled)
        assertTrue(defaults.screenSecurityEnabled)
        assertTrue(defaults.autoConnectTor)
        assertFalse(defaults.aggressiveAdBlock)
        assertFalse(defaults.httpsOnlyMode)
        assertFalse(defaults.resistFingerprinting)
    }

    @Test
    fun `optional privacy toggles persist on and off states in datastore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = UserPreferencesRepository(context)

        prefsRepo.setHttpsOnly(true)
        prefsRepo.setResistFingerprinting(true)
        prefsRepo.setAggressiveAdBlock(true)
        val enabledState = prefsRepo.preferencesFlow.first()
        assertTrue(enabledState.httpsOnlyMode)
        assertTrue(enabledState.resistFingerprinting)
        assertTrue(enabledState.aggressiveAdBlock)

        prefsRepo.setHttpsOnly(false)
        prefsRepo.setResistFingerprinting(false)
        prefsRepo.setAggressiveAdBlock(false)
        val disabledState = prefsRepo.preferencesFlow.first()
        assertFalse(disabledState.httpsOnlyMode)
        assertFalse(disabledState.resistFingerprinting)
        assertFalse(disabledState.aggressiveAdBlock)
    }

    @Test
    fun `onion only mode and duckduckgo onion search persist cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = UserPreferencesRepository(context)

        assertFalse(UserPreferences().onionOnlyMode)
        assertTrue(SearchEngine.DUCKDUCKGO_ONION.host.endsWith(".onion"))

        prefsRepo.setOnionOnlyMode(true)
        prefsRepo.setSearchEngine(SearchEngine.DUCKDUCKGO_ONION)
        val active = prefsRepo.preferencesFlow.first()
        assertTrue(active.onionOnlyMode)
        assertEquals(SearchEngine.DUCKDUCKGO_ONION, active.searchEngine)

        prefsRepo.setOnionOnlyMode(false)
        assertFalse(prefsRepo.preferencesFlow.first().onionOnlyMode)
    }

    @Test
    fun `custom onion shortcuts default to http scheme`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AnomahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = BrowserRepository(db.anomahDao(), UserPreferencesRepository(context))

        repo.addShortcut("My Onion", "example1234567.onion")
        val added = repo.shortcuts.first().first { it.title == "My Onion" }
        assertEquals("http://example1234567.onion", added.url)
        assertEquals("ONION", added.badge)

        db.close()
    }

    @Test
    fun `gecko runtime settings build cleanly for default and custom text zoom`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = com.example.browser.GeckoEngineManager(context)
        val dummyConfig = java.io.File(context.filesDir, "test-gecko-config.yaml").apply {
            writeText("prefs:\n")
        }

        val defaultSettings = manager.buildRuntimeSettings(UserPreferences(pageZoomPercent = 100), dummyConfig)
        assertTrue(defaultSettings.automaticFontSizeAdjustment)

        val zoomedSettings = manager.buildRuntimeSettings(UserPreferences(pageZoomPercent = 130), dummyConfig)
        assertFalse(zoomedSettings.automaticFontSizeAdjustment)
        zoomedSettings.fontSizeFactor = 1.3f
        assertEquals(1.3f, zoomedSettings.fontSizeFactor, 0.01f)

        // Transitioning back from custom zoom to automatic scaling must not throw IllegalStateException
        zoomedSettings.setFontSizeFactor(1.0f)
        zoomedSettings.setAutomaticFontSizeAdjustment(true)
        assertTrue(zoomedSettings.automaticFontSizeAdjustment)
    }
}
