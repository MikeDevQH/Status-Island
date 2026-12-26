package com.statusisland.app.core.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PermissionStatus(
    val canDrawOverlays: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val phoneStateGranted: Boolean = false,
    val locationGranted: Boolean = false,
    val hasCameraFlashHardware: Boolean = false,
) {
    val allCoreGranted: Boolean
        get() = canDrawOverlays && notificationListenerEnabled
}

class PermissionManager(private val context: Context) {

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<PermissionStatus> = _status.asStateFlow()

    fun refresh() {
        _status.value = readCurrentStatus()
    }

    fun readCurrentStatus(): PermissionStatus {
        val canDrawOverlays = Settings.canDrawOverlays(context)
        val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(context)
        val notificationListenerEnabled = context.packageName in enabledListeners

        val phoneStateGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        val locationGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        val hasCameraFlash = context.packageManager
            .hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)

        return PermissionStatus(
            canDrawOverlays = canDrawOverlays,
            notificationListenerEnabled = notificationListenerEnabled,
            phoneStateGranted = phoneStateGranted,
            locationGranted = locationGranted,
            hasCameraFlashHardware = hasCameraFlash,
        )
    }

    fun overlaySettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationListenerSettingsIntent(): Intent = Intent(
        Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
