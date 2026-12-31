package com.example

import android.app.Application
import com.example.data.AudioStorageManager
import com.example.data.NetworkMonitor
import com.example.data.PlaybackPreferencesRepository
import com.example.download.DownloadRegistry
import com.example.download.SurahDownloadCoordinator
import com.example.download.SurahDownloadHelper
import com.example.player.PlaybackControllerClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    val storageManager = AudioStorageManager(application)
    val networkMonitor = NetworkMonitor(application)
    val preferencesRepository = PlaybackPreferencesRepository(application)
    val downloadRegistry = DownloadRegistry()
    val downloadHelper = SurahDownloadHelper(application, okHttpClient, storageManager)
    val downloadCoordinator = SurahDownloadCoordinator(application, storageManager, downloadRegistry)
    val playbackClient = PlaybackControllerClient(
        context = application,
        storageManager = storageManager,
        networkMonitor = networkMonitor,
        preferencesRepository = preferencesRepository
    )
}

class QuranAudioApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
