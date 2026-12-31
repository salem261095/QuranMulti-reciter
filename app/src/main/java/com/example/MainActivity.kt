package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.ui.QuranPlaylistScreen
import com.example.ui.QuranPlaylistViewModel
import com.example.ui.theme.QuranAudioTheme
import com.example.ui.theme.WarmBackground

class MainActivity : ComponentActivity() {

    private val viewModel: QuranPlaylistViewModel by viewModels()
    private var awaitingNotificationPermission: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = WarmBackground.toArgb(),
                darkScrim = WarmBackground.toArgb()
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = WarmBackground.toArgb(),
                darkScrim = WarmBackground.toArgb()
            )
        )

        setContent {
            var askedNotificationPermission by remember { mutableStateOf(false) }
            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { awaitingNotificationPermission = false }
            )

            val requestNotificationsIfNeeded = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotificationPermission) {
                    val granted = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        askedNotificationPermission = true
                        awaitingNotificationPermission = true
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            QuranAudioTheme {
                QuranPlaylistScreen(
                    viewModel = viewModel,
                    onRequestNotificationPermissionIfNeeded = requestNotificationsIfNeeded
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        awaitingNotificationPermission = false
        viewModel.onStart()
    }

    override fun onStop() {
        if (!awaitingNotificationPermission) {
            viewModel.onStop()
        }
        super.onStop()
    }
}
