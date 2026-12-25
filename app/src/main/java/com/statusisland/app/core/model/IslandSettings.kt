package com.statusisland.app.core.model

enum class FeatureId(
    val title: String,
    val subtitle: String,
) {
    MEDIA("Música y Multimedia", "Detecta reproducción activa, portada, progreso y controles"),
    NOTIFICATIONS("Notificaciones", "Muestra alertas entrantes, detalles, abrir y descartar"),
    FLASHLIGHT("Linterna", "Control rápido de linterna e intensidad en hardware compatible"),
    BATTERY("Batería y Carga", "Porcentaje, estado de carga y animaciones al conectar"),
    VOLUME("Volumen", "Control de volumen multimedia con panel interactivo"),
    TIMER("Temporizador", "Refleja el temporizador activo del reloj del móvil y sus controles"),
    STOPWATCH("Cronómetro", "Refleja el cronómetro activo del reloj del móvil y sus botones"),
    RECORDER("Grabadora", "Refleja la grabadora de voz activa del móvil, tiempo y botones"),
    CALLS("Llamadas", "Estado de llamadas permitido por el sistema y acciones rápidas"),
}

enum class IslandStyle(val label: String, val description: String) {
    LIQUID_GLASS("Liquid Glass", "Cristal líquido translúcido con reflejo superior especular"),
    OBSIDIAN_EDGE("Obsidiana Mate", "Superficie profunda minimalista con contorno fino"),
    AURORA_HALO("Halo Aura", "Borde degradado luminoso con el tono de acento activo"),
    FROST_CAPSULE("Cápsula Esmerilada", "Acabado satinado con luz difusa en el perímetro"),
}

enum class ExpansionStyle(val label: String, val description: String) {
    FLUID_MORPH("Morfismo Líquido", "Expansión fluida y recogida directa sin rebote extra"),
    ELASTIC_APPLE("Elástico Suave", "Apertura viva y cierre limpio y amortiguado"),
    INSTANT_SILK("Directo Preciso", "Respuesta ultrarrápida y precisa sin oscilación"),
}

enum class DynamicColorMode(val label: String, val description: String) {
    MANUAL("Manual", "Elige un tema listo o personaliza fondo y acento con el selector"),
    PER_APP("Color de cada app", "Cover de la canción en música, rojo grabadora, verde carga, morado reloj"),
}

data class IslandSettings(
    val isIslandEnabled: Boolean = false,
    val startOnBoot: Boolean = true,
    val collapsedWidthDp: Float = 128f,
    val collapsedHeightDp: Float = 34f,
    val verticalOffsetDp: Float = 6f,
    val horizontalOffsetDp: Float = 0f,
    val cornerRadiusDp: Float = 22f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val accentColorArgb: Long = 0xFFFFFFFFL,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.MANUAL,
    val transparency: Float = 0.94f,
    val iconSizeDp: Float = 17f,
    val animationSpeed: Float = 1.15f,
    val eventDisplayDurationMs: Long = 4500L,
    val autoCollapseEnabled: Boolean = true,
    val autoCollapseDelayMs: Long = 6500L,
    val tapOutsideToCollapse: Boolean = true,
    val keepExpandedOnInteraction: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val showCollapsedProgressRing: Boolean = true,
    val islandStyle: IslandStyle = IslandStyle.LIQUID_GLASS,
    val expansionStyle: ExpansionStyle = ExpansionStyle.FLUID_MORPH,
    val showWhenIdle: Boolean = false,
    val hideInLandscape: Boolean = true,
    val hideNotificationContent: Boolean = false,
    val showMediaTitleInCollapsed: Boolean = true,
    val showChargingPulse: Boolean = true,
    val showVolumeOverlayOnChange: Boolean = true,
    val enabledFeatures: Set<FeatureId> = FeatureId.entries
        .filterNot { it == FeatureId.NOTIFICATIONS }
        .toSet(),
    val excludedMediaPackages: Set<String> = emptySet(),
    val excludedNotificationPackages: Set<String> = emptySet(),
) {
    fun isFeatureEnabled(featureId: FeatureId): Boolean = featureId in enabledFeatures
    fun isMediaAppAllowed(packageName: String): Boolean = packageName !in excludedMediaPackages
    fun isNotificationAppAllowed(packageName: String): Boolean = packageName !in excludedNotificationPackages

    /**
     * Converts animation speed multiplier (0.5x = slower, 2.0x = faster) into duration scale.
     */
    fun durationScale(): Float = (1f / animationSpeed.coerceIn(0.5f, 2.0f))
}
