package com.statusisland.app.app

import android.Manifest
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.statusisland.app.core.ui.theme.StatusTheme
import com.statusisland.app.settings.StatusSettingsScreen
import com.statusisland.app.settings.SettingsViewModel

class MainActivity : AppCompatActivity() {

    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            viewModel.refreshAppLanguage(this@MainActivity)
                            viewModel.refreshPermissionsAndOverlay()
                        }
                        Lifecycle.Event.ON_STOP -> viewModel.clearLiveDraft()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    viewModel.clearLiveDraft()
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            val phonePermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {
                viewModel.refreshPermissionsAndOverlay()
            }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                viewModel.refreshPermissionsAndOverlay()
                if (granted) {
                    viewModel.setWeatherUseGps(true)
                    viewModel.refreshWeatherNow()
                }
            }

            val settings by viewModel.settings.collectAsStateWithLifecycle()

            StatusTheme(accentColor = Color(settings.accentColorArgb)) {
                StatusSettingsScreen(
                    viewModel = viewModel,
                    onRequestPhoneState = {
                        phonePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                    },
                    onRequestLocation = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                )
            }
        }
    }
}
