package com.statusisland.app.features.media

import android.animation.ValueAnimator
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.statusisland.app.R
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.features.notifications.StatusNotificationListenerService
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class MediaPayload(
    val sessionId: String,
    val title: String,
    val artist: String,
    val album: String,
    val appName: String,
    val packageName: String,
    val artwork: Bitmap?,
    val appIcon: Bitmap?,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val appAccentArgb: Long? = null,
    val artworkAccentArgb: Long? = null,
) : IslandPayload

class MediaFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsState: StateFlow<IslandSettings>,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.MEDIA

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent =
        ComponentName(context, StatusNotificationListenerService::class.java)

    private data class TrackedSession(
        val controller: MediaController,
        val callback: MediaController.Callback,
        var basePositionMs: Long = 0L,
        var updateRealtimeMs: Long = 0L,
        var playbackSpeed: Float = 1f,
        var seekLockUntilRealtimeMs: Long = 0L,
        var lastSignature: String = "",
        var eventTimestampMs: Long = System.currentTimeMillis(),
        var cachedAppAccentArgb: Long? = null,
        var lastArtworkHash: Int = 0,
        var cachedArtworkAccentArgb: Long? = null,
    )

    private val trackedSessions = LinkedHashMap<String, TrackedSession>()
    private var isStarted = false
    private var tickerJob: Job? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    override fun start() {
        if (isStarted) return
        isStarted = true
        registerListenerIfPermitted()
    }

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        tickerJob?.cancel()
        tickerJob = null
        detachAllControllers()
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        }
        _events.value = emptyList()
    }

    fun refreshSessions() {
        if (!isStarted) return
        registerListenerIfPermitted()
    }

    fun togglePlayPause(packageName: String) {
        val controller = trackedSessions[packageName]?.controller ?: return
        val state = controller.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
            controller.transportControls.pause()
        } else {
            controller.transportControls.play()
        }
    }

    fun skipToNext(packageName: String) {
        trackedSessions[packageName]?.controller?.transportControls?.skipToNext()
    }

    fun skipToPrevious(packageName: String) {
        trackedSessions[packageName]?.controller?.transportControls?.skipToPrevious()
    }

    fun seekTo(packageName: String, positionMs: Long) {
        val entry = trackedSessions[packageName] ?: return
        val duration = entry.controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)
            ?.coerceAtLeast(0L) ?: 0L
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)

        // Apply optimistic position immediately and lock out stale controller positions briefly
        entry.basePositionMs = clamped
        entry.updateRealtimeMs = SystemClock.elapsedRealtime()
        entry.seekLockUntilRealtimeMs = entry.updateRealtimeMs + 1_100L
        entry.controller.transportControls.seekTo(clamped)
        rebuildEvents(fromTickerOnly = true)
    }

    fun openPlayerApp(packageName: String) {
        val controller = trackedSessions[packageName]?.controller
        val sessionActivity: PendingIntent? = controller?.sessionActivity
        if (sessionActivity != null) {
            runCatching { sessionActivity.send() }
            return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) {
            runCatching { context.startActivity(launchIntent) }
        }
    }

    private fun registerListenerIfPermitted() {
        val hasListenerPerm = context.packageName in
            NotificationManagerCompat.getEnabledListenerPackages(context)
        if (!hasListenerPerm) {
            _events.value = emptyList()
            return
        }
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            mediaSessionManager?.addOnActiveSessionsChangedListener(
                sessionsListener,
                listenerComponent,
            )
            val controllers = mediaSessionManager?.getActiveSessions(listenerComponent).orEmpty()
            syncControllers(controllers)
        }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val activeByPkg = LinkedHashMap<String, MediaController>()
        val settings = settingsState.value
        for (controller in controllers) {
            val pkg = controller.packageName
            if (!settings.isMediaAppAllowed(pkg)) continue
            if (isNonMediaUtilityPackage(pkg)) continue
            val stateCode = controller.playbackState?.state ?: PlaybackState.STATE_NONE
            if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) continue
            if (pkg !in activeByPkg) {
                activeByPkg[pkg] = controller
            }
        }

        val staleKeys = trackedSessions.keys.filter { key ->
            val next = activeByPkg[key]
            next == null || next.sessionToken != trackedSessions[key]?.controller?.sessionToken
        }
        staleKeys.forEach { key ->
            trackedSessions.remove(key)?.let { entry ->
                runCatching { entry.controller.unregisterCallback(entry.callback) }
            }
        }

        activeByPkg.entries.take(4).forEach { (pkg, controller) ->
            if (pkg !in trackedSessions) {
                val callback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        rebuildEvents(fromTickerOnly = false)
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        rebuildEvents(fromTickerOnly = false)
                    }

                    override fun onSessionDestroyed() {
                        refreshSessions()
                    }
                }
                val entry = TrackedSession(controller = controller, callback = callback)
                trackedSessions[pkg] = entry
                runCatching { controller.registerCallback(callback) }
            }
        }

        rebuildEvents(fromTickerOnly = false)
    }

    private fun detachAllControllers() {
        trackedSessions.values.forEach { entry ->
            runCatching { entry.controller.unregisterCallback(entry.callback) }
        }
        trackedSessions.clear()
    }

    private fun rebuildEvents(fromTickerOnly: Boolean) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val result = ArrayList<IslandEvent>(trackedSessions.size)
        var anyPlaying = false

        trackedSessions.values.forEach { entry ->
            val controller = entry.controller
            if (!settingsState.value.isMediaAppAllowed(controller.packageName)) {
                return@forEach
            }
            if (isNonMediaUtilityPackage(controller.packageName)) {
                return@forEach
            }
            val playbackState = controller.playbackState
            val stateCode = playbackState?.state ?: PlaybackState.STATE_NONE
            if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
                return@forEach
            }

            val isPlaying = stateCode == PlaybackState.STATE_PLAYING ||
                stateCode == PlaybackState.STATE_BUFFERING
            if (isPlaying) anyPlaying = true

            val metadata = controller.metadata
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }.orEmpty()
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            val normalizedArtist = artist?.takeIf { it.isNotBlank() }.orEmpty()
            val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
            val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

            val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            val scaledArt = rawArt?.let { scaleBitmap(it, 240) }

            val pkg = controller.packageName
            val appName = resolveAppName(pkg)
            val appIcon = resolveAppIcon(pkg)

            if (entry.cachedAppAccentArgb == null && appIcon != null) {
                entry.cachedAppAccentArgb = extractDominantColor(appIcon)
            }
            val artHash = scaledArt?.let { bitmapSampleHash(it) } ?: 0
            if (scaledArt != null && artHash != entry.lastArtworkHash) {
                entry.lastArtworkHash = artHash
                entry.cachedArtworkAccentArgb = extractDominantColor(scaledArt)
            } else if (scaledArt == null) {
                entry.lastArtworkHash = 0
                entry.cachedArtworkAccentArgb = null
            }

            // Only update base position from controller when not inside an optimistic seek lock
            if (!fromTickerOnly && nowElapsed >= entry.seekLockUntilRealtimeMs) {
                entry.basePositionMs = (playbackState?.position ?: 0L).coerceAtLeast(0L)
                entry.updateRealtimeMs = playbackState?.lastPositionUpdateTime ?: nowElapsed
                entry.playbackSpeed = (playbackState?.playbackSpeed ?: 1f).takeIf { it > 0f } ?: 1f
            } else if (!fromTickerOnly && playbackState != null) {
                // Unlock early if controller caught up to our optimistic seek target
                val delta = kotlin.math.abs(playbackState.position - computeCurrentPosition(entry, isPlaying, durationMs))
                if (delta < 1_500L) {
                    entry.seekLockUntilRealtimeMs = 0L
                    entry.basePositionMs = playbackState.position.coerceAtLeast(0L)
                    entry.updateRealtimeMs = playbackState.lastPositionUpdateTime
                    entry.playbackSpeed = (playbackState.playbackSpeed).takeIf { it > 0f } ?: 1f
                }
            }

            // Keep event timestamp stable across progress ticks; update only on track/play state change
            val signature = "$pkg|$title|$artist|$isPlaying"
            if (signature != entry.lastSignature) {
                entry.lastSignature = signature
                entry.eventTimestampMs = nowWall
            }

            val computedPos = computeCurrentPosition(entry, isPlaying, durationMs)
            val payload = MediaPayload(
                sessionId = pkg,
                title = title,
                artist = normalizedArtist,
                album = album,
                appName = appName,
                packageName = pkg,
                artwork = scaledArt,
                appIcon = appIcon,
                isPlaying = isPlaying,
                positionMs = computedPos,
                durationMs = durationMs,
                appAccentArgb = entry.cachedAppAccentArgb,
                artworkAccentArgb = entry.cachedArtworkAccentArgb,
            )

            result.add(
                IslandEvent(
                    id = "media_$pkg",
                    featureId = FeatureId.MEDIA,
                    priority = if (isPlaying) IslandPriority.MEDIUM else IslandPriority.LOW,
                    timestampMs = entry.eventTimestampMs,
                    isOngoing = true,
                    isTransientAlert = false,
                    payload = payload,
                ),
            )
        }

        _events.value = result.sortedByDescending { it.priority.weight }
        manageTicker(anyPlaying)
    }

    private fun computeCurrentPosition(
        entry: TrackedSession,
        isPlaying: Boolean,
        durationMs: Long,
    ): Long {
        val raw = if (isPlaying) {
            val elapsed = (SystemClock.elapsedRealtime() - entry.updateRealtimeMs).coerceAtLeast(0L)
            entry.basePositionMs + (elapsed * entry.playbackSpeed).toLong()
        } else {
            entry.basePositionMs
        }
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
    }

    private fun manageTicker(anyPlaying: Boolean) {
        tickerJob?.cancel()
        if (!anyPlaying) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(450L)
                val currentList = _events.value
                if (currentList.isEmpty()) break
                val updated = currentList.map { event ->
                    val payload = event.payload as? MediaPayload ?: return@map event
                    val entry = trackedSessions[payload.packageName] ?: return@map event
                    if (!payload.isPlaying) return@map event
                    val nextPos = computeCurrentPosition(entry, true, payload.durationMs)
                    event.copy(payload = payload.copy(positionMs = nextPos))
                }
                _events.value = updated
            }
        }
    }

    private fun resolveAppName(packageName: String): String = runCatching {
        val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(appInfo).toString()
    }.getOrDefault(packageName)

    private fun resolveAppIcon(packageName: String): Bitmap? = runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawableToBitmap(drawable, 72)
    }.getOrNull()

    companion object {
        private val excludedUtilityHints = listOf(
            "voicenote",
            "voicerecorder",
            "soundrecorder",
            "audiorecorder",
            "apps.recorder",
            "clockpackage",
            "deskclock",
            "alarmclock",
        )

        internal fun isNonMediaUtilityPackage(packageName: String): Boolean {
            val lower = packageName.lowercase()
            return excludedUtilityHints.any { lower.contains(it) }
        }

        internal fun scaleBitmap(src: Bitmap, maxSize: Int): Bitmap {
            val width = src.width
            val height = src.height
            if (width <= maxSize && height <= maxSize) return src
            val ratio = maxSize.toFloat() / maxOf(width, height).toFloat()
            return Bitmap.createScaledBitmap(
                src,
                (width * ratio).toInt().coerceAtLeast(1),
                (height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        }

        internal fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return scaleBitmap(drawable.bitmap, sizePx)
            }
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            return bitmap
        }

        private fun bitmapSampleHash(bitmap: Bitmap): Int {
            val w = (bitmap.width - 1).coerceAtLeast(0)
            val h = (bitmap.height - 1).coerceAtLeast(0)
            val p1 = bitmap.getPixel(w / 2, h / 2)
            val p2 = bitmap.getPixel(w / 4, h / 4)
            val p3 = bitmap.getPixel((w * 3) / 4, h / 4)
            val p4 = bitmap.getPixel(w / 4, (h * 3) / 4)
            val p5 = bitmap.getPixel((w * 3) / 4, (h * 3) / 4)
            var hash = 17
            hash = 31 * hash + bitmap.width
            hash = 31 * hash + bitmap.height
            hash = 31 * hash + p1
            hash = 31 * hash + p2
            hash = 31 * hash + p3
            hash = 31 * hash + p4
            hash = 31 * hash + p5
            return hash
        }

        /**
         * Fast pure-Kotlin vibrant color extractor from a downsampled bitmap.
         * Prefers saturated mid-bright colors so white/black margins don't dominate.
         */
        internal fun extractDominantColor(bitmap: Bitmap): Long? = runCatching {
            val sample = scaleBitmap(bitmap, 28)
            val buckets = HashMap<Int, Float>()
            val bucketRgb = HashMap<Int, FloatArray>()
            val hsv = FloatArray(3)
            for (y in 0 until sample.height step 2) {
                for (x in 0 until sample.width step 2) {
                    val px = sample.getPixel(x, y)
                    val a = android.graphics.Color.alpha(px)
                    if (a < 180) continue
                    android.graphics.Color.colorToHSV(px, hsv)
                    if (hsv[2] < 0.12f) continue
                    val hueBucket = (hsv[0] / 24f).toInt().coerceIn(0, 15)
                    val saturationWeight = if (hsv[1] > 0.22f) (hsv[1] * 3.0f) else 0.15f
                    val brightnessWeight = if (hsv[2] in 0.25f..0.92f) 1.3f else 0.5f
                    val weight = saturationWeight * brightnessWeight
                    buckets[hueBucket] = (buckets[hueBucket] ?: 0f) + weight
                    val acc = bucketRgb.getOrPut(hueBucket) { floatArrayOf(0f, 0f, 0f, 0f) }
                    acc[0] += android.graphics.Color.red(px) * weight
                    acc[1] += android.graphics.Color.green(px) * weight
                    acc[2] += android.graphics.Color.blue(px) * weight
                    acc[3] += weight
                }
            }
            val bestBucket = buckets.maxByOrNull { it.value }?.key ?: return@runCatching null
            val acc = bucketRgb[bestBucket] ?: return@runCatching null
            if (acc[3] <= 0f) return@runCatching null
            val r = (acc[0] / acc[3]).toInt().coerceIn(0, 255)
            val g = (acc[1] / acc[3]).toInt().coerceIn(0, 255)
            val b = (acc[2] / acc[3]).toInt().coerceIn(0, 255)
            android.graphics.Color.rgb(r, g, b).toLong() and 0xFFFFFFFFL
        }.getOrNull()
    }
}

class MediaFeatureRenderer(
    private val module: MediaFeatureModule,
) : IslandFeatureRenderer {
    override val featureId: FeatureId = FeatureId.MEDIA

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? MediaPayload ?: return
        val colors = LocalIslandColors.current
        val iconSize = settings.iconSizeDp.dp
        val art = payload.artwork ?: payload.appIcon
        val reduceMotion = remember {
            runCatching { !ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
        }
        val spinAngle = remember(payload.sessionId) { Animatable(0f) }

        LaunchedEffect(payload.isPlaying, reduceMotion, payload.sessionId) {
            if (payload.isPlaying && !reduceMotion) {
                while (true) {
                    val start = spinAngle.value % 360f
                    spinAngle.snapTo(start)
                    spinAngle.animateTo(
                        targetValue = start + 360f,
                        animationSpec = tween(
                            durationMillis = 8000,
                            easing = LinearEasing,
                        ),
                    )
                }
            }
        }

        val spinModifier = Modifier.graphicsLayer {
            rotationZ = spinAngle.value
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (art != null) {
                Image(
                    bitmap = art.asImageBitmap(),
                    contentDescription = payload.album,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(iconSize + 5.dp)
                        .then(spinModifier)
                        .clip(CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(iconSize + 5.dp)
                        .then(spinModifier)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = colors.accentOnSurface,
                        modifier = Modifier.size(iconSize - 3.dp),
                    )
                }
            }

            if (settings.showMediaTitleInCollapsed) {
                Text(
                    text = payload.title.ifBlank { stringResource(R.string.media_no_title) },
                    color = colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? MediaPayload ?: return
        val colors = LocalIslandColors.current
        if (payload.isPlaying) {
            MiniEqualizerBars(color = colors.accentOnSurface)
        } else {
            Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = stringResource(R.string.media_paused),
                tint = colors.onSurfaceMuted,
                modifier = Modifier.size(14.dp),
            )
        }
    }

    @Composable
    override fun ExpandedContent(
        event: IslandEvent,
        settings: IslandSettings,
        onInteract: () -> Unit,
        onCollapse: () -> Unit,
    ) {
        val payload = event.payload as? MediaPayload ?: return
        val colors = LocalIslandColors.current
        val artistLabel = payload.artist.ifBlank { stringResource(R.string.media_unknown_artist) }
        val subtitle = if (payload.appName.isBlank()) {
            artistLabel
        } else {
            "$artistLabel · ${payload.appName}"
        }

        var isScrubbing by remember(payload.sessionId) { mutableStateOf(false) }
        var scrubFraction by remember(payload.sessionId) { mutableFloatStateOf(0f) }
        var holdSeekUntilMs by remember(payload.sessionId) { mutableLongStateOf(0L) }
        var heldFraction by remember(payload.sessionId) { mutableFloatStateOf(0f) }

        val liveFraction = if (payload.durationMs > 0L) {
            (payload.positionMs.toFloat() / payload.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val nowMs = SystemClock.elapsedRealtime()
        val targetFraction = when {
            isScrubbing -> scrubFraction
            nowMs < holdSeekUntilMs -> heldFraction
            else -> liveFraction
        }

        val animatedFraction by animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = tween(durationMillis = if (isScrubbing) 0 else 220, easing = LinearEasing),
            label = "mediaProgress",
        )

        val displayPositionMs = if (isScrubbing || nowMs < holdSeekUntilMs) {
            (targetFraction * payload.durationMs).toLong()
        } else {
            payload.positionMs
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val art = payload.artwork ?: payload.appIcon
                if (art != null) {
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = payload.title.ifBlank {
                            stringResource(R.string.media_no_title)
                        },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onInteract()
                                module.openPlayerApp(payload.packageName)
                                onCollapse()
                            },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = colors.accentOnSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(11.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.title.ifBlank { stringResource(R.string.media_no_title) },
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        color = colors.onSurfaceMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = {
                        onInteract()
                        module.openPlayerApp(payload.packageName)
                        onCollapse()
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.media_open_player),
                        tint = colors.onSurfaceMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (payload.durationMs > 0L) {
                Spacer(modifier = Modifier.height(10.dp))
                WaveformTimelineBar(
                    fraction = if (isScrubbing) scrubFraction else animatedFraction,
                    isPlaying = payload.isPlaying,
                    isDragging = isScrubbing,
                    accentColor = colors.accentOnSurface,
                    unplayedColor = colors.onSurface.copy(alpha = 0.22f),
                    headColor = colors.onSurface,
                    onScrubStart = { frac ->
                        onInteract()
                        isScrubbing = true
                        scrubFraction = frac
                    },
                    onScrubChange = { frac ->
                        onInteract()
                        scrubFraction = frac
                    },
                    onScrubEnd = {
                        onInteract()
                        val targetMs = (scrubFraction * payload.durationMs).toLong()
                        heldFraction = scrubFraction
                        holdSeekUntilMs = SystemClock.elapsedRealtime() + 950L
                        isScrubbing = false
                        module.seekTo(payload.packageName, targetMs)
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatDurationMs(displayPositionMs),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceMuted,
                        fontSize = 10.sp,
                    )
                    Text(
                        text = formatDurationMs(payload.durationMs),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceMuted,
                        fontSize = 10.sp,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        onInteract()
                        module.skipToPrevious(payload.packageName)
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.media_previous_track),
                        tint = colors.onSurface.copy(alpha = 0.9f),
                        modifier = Modifier.size(24.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable {
                            onInteract()
                            module.togglePlayPause(payload.packageName)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (payload.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (payload.isPlaying) R.string.media_pause else R.string.media_play,
                        ),
                        tint = colors.onAccent,
                        modifier = Modifier.size(23.dp),
                    )
                }

                IconButton(
                    onClick = {
                        onInteract()
                        module.skipToNext(payload.packageName)
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.media_next_track),
                        tint = colors.onSurface.copy(alpha = 0.9f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveformTimelineBar(
    fraction: Float,
    isPlaying: Boolean,
    isDragging: Boolean,
    accentColor: Color,
    unplayedColor: Color,
    headColor: Color,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: () -> Unit,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val barCount = 34
    val baseProfile = remember {
        List(barCount) { idx ->
            val v = 0.34f + 0.38f * kotlin.math.abs(kotlin.math.sin(idx * 0.78f))
            v.coerceIn(0.28f, 0.78f)
        }
    }

    val infinite = rememberInfiniteTransition(label = "waveScrub")
    val phaseA by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavePhaseA",
    )
    val phaseB by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 860, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wavePhaseB",
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onScrubStart(frac)
                    onScrubEnd()
                }
            }
            .pointerInput(Unit) {
                var currentFrac = clamped
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        currentFrac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onScrubStart(currentFrac)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        currentFrac = (currentFrac + dragAmount / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onScrubChange(currentFrac)
                    },
                    onDragEnd = { onScrubEnd() },
                    onDragCancel = { onScrubEnd() },
                )
            },
    ) {
        val totalW = size.width
        val totalH = size.height
        val barWidth = 2.4.dp.toPx()
        val maxBarH = if (isDragging) totalH * 0.92f else totalH * 0.80f
        val minBarH = 3.dp.toPx()
        val step = (totalW - barWidth) / (barCount - 1).coerceAtLeast(1)
        val progressX = totalW * clamped

        for (i in 0 until barCount) {
            val x = i * step
            val centerNorm = (x + barWidth * 0.5f) / totalW.coerceAtLeast(1f)
            val isPlayed = centerNorm <= clamped

            val waveFactor = if (isPlaying && isPlayed) {
                val w1 = kotlin.math.sin(phaseA + i * 0.55f) * 0.5f + 0.5f
                val w2 = kotlin.math.cos(phaseB + i * 0.95f) * 0.5f + 0.5f
                (0.32f + w1 * 0.42f + w2 * 0.26f).coerceIn(0.28f, 1f)
            } else {
                baseProfile[i]
            }

            val barH = (maxBarH * waveFactor).coerceAtLeast(minBarH)
            val top = (totalH - barH) * 0.5f
            val color = if (isPlayed) accentColor else unplayedColor

            drawRoundRect(
                color = color,
                topLeft = Offset(x, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f),
            )
        }

        // Crisp needle playhead synced with scrub position
        val headWidth = if (isDragging) 3.dp.toPx() else 2.2.dp.toPx()
        val headHeight = if (isDragging) totalH * 0.96f else totalH * 0.84f
        val headX = (progressX - headWidth * 0.5f).coerceIn(0f, (totalW - headWidth).coerceAtLeast(0f))
        drawRoundRect(
            color = headColor,
            topLeft = Offset(headX, (totalH - headHeight) * 0.5f),
            size = Size(headWidth, headHeight),
            cornerRadius = CornerRadius(headWidth * 0.5f, headWidth * 0.5f),
        )
    }
}

@Composable
private fun MiniEqualizerBars(color: Color) {
    val infinite = rememberInfiniteTransition(label = "eq")
    val bar1 by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1",
    )
    val bar2 by infinite.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2",
    )
    val bar3 by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(14.dp),
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height((13f * fraction).dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
