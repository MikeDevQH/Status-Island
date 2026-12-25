package com.statusisland.app.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.statusisland.app.core.prefs.SettingsRepository
import com.statusisland.app.overlay.IslandOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = SettingsRepository(context.applicationContext)
                val settings = repo.settings.first()
                if (settings.isIslandEnabled &&
                    settings.startOnBoot &&
                    Settings.canDrawOverlays(context)
                ) {
                    IslandOverlayService.start(context.applicationContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
