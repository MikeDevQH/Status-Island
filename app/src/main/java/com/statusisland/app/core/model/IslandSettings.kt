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
    WEATHER("Clima", "Temperatura e icono del tiempo real de forma continua en la isla"),
}

enum class IslandStyle(val label: String, val description: String) {
    LIQUID_GLASS("Liquid Glass", "Cristal líquido translúcido con reflejo superior especular"),
    OBSIDIAN_EDGE("Obsidiana Mate", "Superficie profunda minimalista con contorno fino"),
    AURORA_HALO("Halo Aura", "Borde degradado luminoso con el tono de acento activo"),
    FROST_CAPSULE("Cápsula Esmerilada", "Acabado satinado con luz difusa en el perímetro"),
}

enum class DynamicColorMode(val label: String, val description: String) {
    MANUAL("Manual", "Elige un tema listo o personaliza fondo y acento con el selector"),
    PER_APP("Color de cada app", "Cover de la canción en música, rojo grabadora, verde carga, morado reloj"),
}

enum class IslandExpansionStyle(val label: String, val description: String) {
    GROW(
        "Crecer y contraer",
        "Crece suavemente desde la píldora hacia abajo y vuelve a achicarse igual",
    ),
    DROP_ELASTIC(
        "Despliegue elástico",
        "Desciende con fluidez desde arriba con un rebote mínimo y natural",
    ),
    BLOOM_FADE(
        "Floración suave",
        "Zoom delicado con fundido progresivo, limpio y sin rebote",
    ),
}

data class IslandSettings(
    val isIslandEnabled: Boolean = false,
    val startOnBoot: Boolean = true,
    val collapsedWidthDp: Float = 128f,
    val collapsedHeightDp: Float = 34f,
    val verticalOffsetDp: Float = 6f,
    val horizontalOffsetDp: Float = 0f,
    val cornerRadiusDp: Float = 17f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val accentColorArgb: Long = 0xFFFFFFFFL,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.MANUAL,
    val transparency: Float = 0.94f,
    val iconSizeDp: Float = 17f,
    val eventDisplayDurationMs: Long = 4500L,
    val expansionStyle: IslandExpansionStyle = IslandExpansionStyle.GROW,
    val animationDurationMs: Int = 300,
    val animationSpeed: Float = 1.0f,
    val autoCollapseEnabled: Boolean = true,
    val autoCollapseDelayMs: Long = 6500L,
    val tapOutsideToCollapse: Boolean = true,
    val swipeDownQuickAccessEnabled: Boolean = true,
    val swipeUpToHideEnabled: Boolean = true,
    val swipeSidesToSwitchEnabled: Boolean = true,
    val keepExpandedOnInteraction: Boolean = true,
    val showCollapsedProgressRing: Boolean = true,
    val islandStyle: IslandStyle = IslandStyle.LIQUID_GLASS,
    val showWhenIdle: Boolean = false,
    val hideInLandscape: Boolean = true,
    val hideNotificationContent: Boolean = false,
    val showMediaTitleInCollapsed: Boolean = true,
    val showChargingPulse: Boolean = true,
    val showVolumeOverlayOnChange: Boolean = true,
    val weatherUseGps: Boolean = false,
    val weatherCityQuery: String = "",
    val weatherUseFahrenheit: Boolean = false,
    val weatherCachedJson: String? = null,
    val enabledFeatures: Set<FeatureId> = FeatureId.entries
        .filterNot { it == FeatureId.NOTIFICATIONS }
        .toSet(),
    val excludedMediaPackages: Set<String> = emptySet(),
    val excludedNotificationPackages: Set<String> = emptySet(),
) {
    fun isFeatureEnabled(featureId: FeatureId): Boolean = featureId in enabledFeatures
    fun isMediaAppAllowed(packageName: String): Boolean = packageName !in excludedMediaPackages
    fun isNotificationAppAllowed(packageName: String): Boolean = packageName !in excludedNotificationPackages

    val effectiveExpandDurationMs: Int
        get() = (animationDurationMs.coerceIn(150, 650) / animationSpeed.coerceIn(0.5f, 2.0f))
            .toInt()
            .coerceIn(90, 950)

    val effectiveCollapseDurationMs: Int
        get() = (effectiveExpandDurationMs * 0.80f)
            .toInt()
            .coerceIn(75, 760)
}
