# Add project specific ProGuard rules here.
-keepattributes *Annotation*

# Strip verbose and debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

# Keep system-bound components explicitly for R8 safety
-keep class com.statusisland.app.app.BootReceiver { *; }
-keep class com.statusisland.app.features.notifications.StatusNotificationListenerService { *; }
-keep class com.statusisland.app.overlay.StatusAccessibilityOverlayService { *; }
-keep class com.statusisland.app.overlay.IslandOverlayService { *; }
-keep class androidx.appcompat.app.AppLocalesMetadataHolderService { *; }
