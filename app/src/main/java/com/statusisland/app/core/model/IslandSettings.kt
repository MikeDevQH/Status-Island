package com.statusisland.app.core.model

enum class FeatureId(
    val title: String,
    val subtitle: String,
) {
    MEDIA("Música y videos", "Muestra lo que se reproduce con portada, progreso y botones"),
    WEATHER("Clima", "Muestra la temperatura y el icono del tiempo siempre a la vista"),
    BATTERY("Batería y carga", "Avisa al conectar el cargador y muestra el nivel de batería"),
    VOLUME("Volumen", "Controla el volumen multimedia desde la isla"),
    FLASHLIGHT("Linterna", "Enciende, apaga y regula la linterna al instante"),
    TIMER("Temporizador", "Muestra la cuenta regresiva del reloj de tu teléfono"),
    STOPWATCH("Cronómetro", "Muestra el tiempo del cronómetro de tu teléfono"),
    RECORDER("Grabadora", "Muestra cuando estás grabando una nota de voz"),
    CALLS("Llamadas", "Muestra cuándo entra o hay una llamada activa"),
    NOTIFICATIONS("Notificaciones", "Muestra los avisos que te llegan y permite abrirlos o cerrarlos"),
}

enum class IslandStyle(val label: String, val description: String) {
    LIQUID_GLASS("Cristal líquido", "Translúcido con un brillo suave en el borde superior"),
    PURE_BORDERLESS("Sin bordes", "Puro y limpio, sin ninguna línea alrededor para fundirse con la cámara"),
    OBSIDIAN_EDGE("Titanio satinado", "Acabado metálico oscuro con luz diagonal y filo sutil"),
    AURORA_HALO("Aura luminosa", "Brillo de color en el contorno y resplandor interior suave"),
    FROST_CAPSULE("Hielo esmerilado", "Translúcido satinado con reflejo perlado y bordes claros"),
}

enum class DynamicColorMode(val label: String, val description: String) {
    MANUAL("Tu color", "Usa un tema listo o elige exactamente el fondo y color que prefieras"),
    PER_APP("Según cada app", "Cambia solo: portada en música, verde en carga, rojo en grabadora y más"),
}

enum class IslandExpansionStyle(val label: String, val description: String) {
    GROW(
        "Crecer desde la píldora",
        "Se agranda suavemente hacia abajo y se vuelve a encoger igual",
    ),
    DROP_ELASTIC(
        "Bajada elástica",
        "Desciende con un pequeño rebote suave y natural",
    ),
    BLOOM_FADE(
        "Aparición suave",
        "Se deja ver poco a poco con un zoom ligero, sin rebote",
    ),
}

data class IslandSettings(
    val isIslandEnabled: Boolean = false,
    val startOnBoot: Boolean = true,
    val collapsedWidthDp: Float = 128f,
    val collapsedHeightDp: Float = 34f,
    val verticalOffsetDp: Float = 6f,
    val horizontalOffsetDp: Float = 0f,
    val dockToTopEdge: Boolean = false,
    val cornerRadiusDp: Float = 17f,
    val perCornerRadiusEnabled: Boolean = false,
    val topStartCornerDp: Float = 17f,
    val topEndCornerDp: Float = 17f,
    val bottomStartCornerDp: Float = 17f,
    val bottomEndCornerDp: Float = 17f,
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
    val expandedIslandStyle: IslandStyle = IslandStyle.LIQUID_GLASS,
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

    fun effectiveCollapsedCornersDp(): IslandCornerRadii {
        val maxCorner = (collapsedHeightDp / 2f).coerceAtLeast(4f)
        return if (perCornerRadiusEnabled) {
            IslandCornerRadii(
                topStart = topStartCornerDp.coerceIn(0f, maxCorner),
                topEnd = topEndCornerDp.coerceIn(0f, maxCorner),
                bottomEnd = bottomEndCornerDp.coerceIn(0f, maxCorner),
                bottomStart = bottomStartCornerDp.coerceIn(0f, maxCorner),
            )
        } else {
            val r = cornerRadiusDp.coerceIn(0f, maxCorner)
            IslandCornerRadii(r, r, r, r)
        }
    }

    fun effectiveExpandedCornersDp(): IslandCornerRadii {
        val maxCorner = (collapsedHeightDp / 2f).coerceAtLeast(4f)
        fun scaleCorner(rawDp: Float): Float {
            val clamped = rawDp.coerceIn(0f, maxCorner)
            return if (clamped <= 0.5f) {
                0f
            } else {
                val ratio = (clamped / maxCorner).coerceIn(0f, 1f)
                6f + 22f * ratio
            }
        }
        val collapsed = effectiveCollapsedCornersDp()
        val scaled = IslandCornerRadii(
            topStart = scaleCorner(collapsed.topStart),
            topEnd = scaleCorner(collapsed.topEnd),
            bottomEnd = scaleCorner(collapsed.bottomEnd),
            bottomStart = scaleCorner(collapsed.bottomStart),
        )
        if (!dockToTopEdge) return scaled
        // When docked flush at the top edge, the expanded card floats cleanly below
        // the top bezel so all four corners should stay smoothly rounded.
        val minFloatingCorner = 22f
        return IslandCornerRadii(
            topStart = maxOf(scaled.topStart, scaled.bottomStart, minFloatingCorner),
            topEnd = maxOf(scaled.topEnd, scaled.bottomEnd, minFloatingCorner),
            bottomEnd = maxOf(scaled.bottomEnd, minFloatingCorner),
            bottomStart = maxOf(scaled.bottomStart, minFloatingCorner),
        )
    }
}

data class IslandCornerRadii(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
)
