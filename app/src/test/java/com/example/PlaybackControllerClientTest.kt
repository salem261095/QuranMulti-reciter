package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.AudioStorageManager
import com.example.data.NetworkMonitor
import com.example.data.PlaybackPreferencesRepository
import com.example.data.ReciterCatalog
import com.example.data.SurahCatalog
import com.example.player.PlaybackControllerClient
import com.example.player.PlaybackMessageBus
import com.example.player.QuranPlaybackService
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackControllerClientTest {

    @Test
    fun `selecting downloaded surah updates active surah and switching reciter sticks`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val serviceController = Robolectric.buildService(QuranPlaybackService::class.java).create()
        val service = serviceController.get()
        val serviceIntent = android.content.Intent(app, QuranPlaybackService::class.java)
        val serviceBinder = service.onBind(serviceIntent)
        val component = ComponentName(app, QuranPlaybackService::class.java)
        shadowOf(app).setComponentNameAndServiceForBindService(component, serviceBinder)

        val storage = AudioStorageManager(app)
        val networkMonitor = NetworkMonitor(app)
        val prefs = PlaybackPreferencesRepository(app)
        val client = PlaybackControllerClient(
            context = app,
            storageManager = storage,
            networkMonitor = networkMonitor,
            preferencesRepository = prefs
        )

        val surah5 = SurahCatalog.getSurah(5)
        val downloaded = storage.getDownloadedFile(surah5, ReciterCatalog.AMER)
        downloaded.parentFile?.mkdirs()
        downloaded.writeBytes(byteArrayOf(1, 2, 3, 4))

        try {
            client.connect()
            val connectDeadline = System.currentTimeMillis() + 3000L
            while (!client.uiState.value.isConnected && System.currentTimeMillis() < connectDeadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }

            client.playSurah(5)
            val deadline = System.currentTimeMillis() + 3000L
            while (client.uiState.value.currentSurahNumber != 5 && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            assertEquals(5, client.uiState.value.currentSurahNumber)

            client.switchReciter(ReciterCatalog.NUFAIS)
            val reciterDeadline = System.currentTimeMillis() + 3000L
            while (client.uiState.value.currentReciter.id != ReciterCatalog.NUFAIS.id && System.currentTimeMillis() < reciterDeadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            assertEquals(ReciterCatalog.NUFAIS.id, client.uiState.value.currentReciter.id)
        } finally {
            client.disconnect()
            shadowOf(Looper.getMainLooper()).idle()
            serviceController.destroy()
            storage.deleteDownloaded(surah5, ReciterCatalog.AMER)
        }
    }

    @Test
    fun `selecting non downloaded surah offline emits error message`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        shadowOf(cm).setActiveNetworkInfo(null)
        shadowOf(cm).clearAllNetworks()

        val storage = AudioStorageManager(context)
        val networkMonitor = NetworkMonitor(context)
        org.junit.Assert.assertFalse("Expected offline in test", networkMonitor.isOnlineNow())
        val prefs = PlaybackPreferencesRepository(context)
        val client = PlaybackControllerClient(
            context = context,
            storageManager = storage,
            networkMonitor = networkMonitor,
            preferencesRepository = prefs
        )

        val surah10 = SurahCatalog.getSurah(10)
        storage.deleteDownloaded(surah10, ReciterCatalog.AMER)

        try {
            val messageDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                withTimeout(3000L) {
                    PlaybackMessageBus.messages.first()
                }
            }
            client.playSurah(10)
            val deadline = System.currentTimeMillis() + 3000L
            while (!messageDeferred.isCompleted && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.yield()
                Thread.sleep(10)
            }
            val msg = messageDeferred.await()
            assertTrue(msg.isNotBlank())
        } finally {
            client.disconnect()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
