package com.statusisland.app.features.live

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusisland.app.R
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.island.IslandPayload
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

enum class MirroredLiveKind {
    TIMER,
    STOPWATCH,
    RECORDER,
}

data class MirroredNotificationAction(
    val id: String,
    val label: String,
    val actionIntent: PendingIntent,
)

data class MirroredLivePayload(
    val kind: MirroredLiveKind,
    val key: String,
    val packageName: String,
    val appName: String,
    val appIcon: Bitmap?,
    val title: String,
    val subtitle: String,
    val fallbackTimeText: String = "",
    val usesChronometer: Boolean,
    val isCountDown: Boolean,
    val baseTimeWallMs: Long,
    val isPaused: Boolean,
    val actions: List<MirroredNotificationAction>,
    val contentIntent: PendingIntent?,
    val postTimeMs: Long,
) : IslandPayload

internal data class ExtractedClockInfo(
    val usesChronometer: Boolean,
    val isCountDown: Boolean,
    val baseTimeWallMs: Long,
    val fallbackTimeText: String,
)

internal object LiveNotificationClassifier {

    private val clockPkgHints = listOf(
        "deskclock",
        "clock",
        "sec.android.app.clockpackage",
        "alarm",
        "timer",
        "stopwatch",
    )

    private val recorderPkgHints = listOf(
        "voicerecorder",
        "voicenote",
        "soundrecorder",
        "recorder",
        "audiorecorder",
        "sec.android.app.voicenote",
        "miui.voiceassist",
        "google.android.apps.recorder",
    )

    private val recorderActionWords = listOf(
        "paus", "reanud", "continu", "deten", "parar", "guard", "descart",
        "pause", "resume", "stop", "save", "discard", "record", "grabar",
    )

    private val finishedRecordingWords = listOf(
        "guardado", "guardada", "saved", "exportado", "exportada", "transcrip",
    )

    private val timerWords = listOf(
        "temporizador", "timer", "cuenta atrás", "cuenta regresiva", "countdown", "min restantes",
    )

    private val stopwatchWords = listOf(
        "cronómetro", "cronometro", "stopwatch", "tiempo transcurrido", "elapsed", "vuelta", "lap", "parcial",
    )

    private val recorderWords = listOf(
        "grabando", "recording", "grabación", "grabacion", "nota de voz", "voice note",
        "grabadora", "voice recorder", "sound recorder",
    )

    private val pausedWords = listOf(
        "pausado", "en pausa", "paused", "detenido", "en espera",
    )

    private val resumeActionWords = listOf(
        "reanud", "continu", "resume", "play", "iniciar", "start", "seguir", "reproduc",
    )

    private val pauseActionWords = listOf(
        "paus", "pause", "suspend",
    )

    private val timeRegex = Regex("""(\d{1,2})\s*:\s*(\d{2})(?:\s*:\s*(\d{2}))?""")
    private val endTimeClockRegex = Regex(
        """(?:(?:a\s+las|at|finaliza|termina|ends?|hasta|suena|vence|fin(?:\s+a\s+las)?|alarm)\s*(?:a\s+las|at)?\s*)?(\d{1,2})\s*:\s*(\d{2})\s*(a\.?\s*m\.?|p\.?\s*m\.?)?""",
        RegexOption.IGNORE_CASE,
    )
    private val endTimePrefixRegex = Regex(
        """(a\s+las|at|finaliza|termina|ends?|hasta|suena|vence|alarm|a\.?\s*m\.?|p\.?\s*m\.?)""",
        RegexOption.IGNORE_CASE,
    )
    private val hmsWordsRegex = Regex(
        """(?:(\d{1,2})\s*(?:h|hr|hora|horas)\s*)?(?:(\d{1,2})\s*(?:m|min|minuto|minutos)\s*)?(\d{1,2})\s*(?:s|seg|segundo|segundos)""",
        RegexOption.IGNORE_CASE,
    )
    private val hmOnlyWordsRegex = Regex(
        """(?:(\d{1,2})\s*(?:h|hr|hora|horas)\s*)?(\d{1,2})\s*(?:m|min|minuto|minutos)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun classify(
        packageName: String,
        notification: Notification,
        title: String,
        text: String,
        subText: String = "",
        isOngoing: Boolean = false,
        appName: String = "",
    ): MirroredLiveKind? {
        val pkgLower = packageName.lowercase(Locale.ROOT)
        val extras = notification.extras
        val nowbarPrimary = extras?.getCharSequence("android.ongoingActivityNoti.nowbarPrimaryInfo")?.toString().orEmpty()
        val nowbarSecondary = extras?.getCharSequence("android.ongoingActivityNoti.secondaryInfo")?.toString().orEmpty()
        val shortCritical = extras?.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
        val combined = "$title $text $subText $nowbarPrimary $nowbarSecondary $shortCritical".lowercase(Locale.ROOT)
        val actionLabels = notification.actions
            ?.mapNotNull { it.title?.toString()?.lowercase(Locale.ROOT) }
            ?.joinToString(" ")
            .orEmpty()
        val haystack = "$combined $appName $actionLabels".lowercase(Locale.ROOT)

        val isClockPkg = clockPkgHints.any { pkgLower.contains(it) }
        val isRecorderPkg = recorderPkgHints.any { pkgLower.contains(it) }
        val isCountDown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            extras?.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) == true
        } else {
            false
        }
        val usesChronometer = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true

        val isFinishedRecording = finishedRecordingWords.any { combined.contains(it) }
        if (isRecorderPkg &&
            !isFinishedRecording &&
            (isOngoing || usesChronometer ||
                recorderWords.any { haystack.contains(it) } ||
                recorderActionWords.any { actionLabels.contains(it) })
        ) {
            return MirroredLiveKind.RECORDER
        }
        if (recorderWords.any { combined.contains(it) } && (usesChronometer || isOngoing)) {
            return MirroredLiveKind.RECORDER
        }

        if (isCountDown && (isClockPkg || notification.category == Notification.CATEGORY_ALARM || timerWords.any { haystack.contains(it) })) {
            return MirroredLiveKind.TIMER
        }
        if (isClockPkg && timerWords.any { haystack.contains(it) }) {
            return MirroredLiveKind.TIMER
        }

        if (isClockPkg && (stopwatchWords.any { haystack.contains(it) } || (usesChronometer && !isCountDown))) {
            return MirroredLiveKind.STOPWATCH
        }
        if (stopwatchWords.any { combined.contains(it) } && usesChronometer) {
            return MirroredLiveKind.STOPWATCH
        }

        return null
    }

    /**
     * Reads live Chronometer base or time text from EVERY sanctioned Notification surface:
     * extras, Android 16/17 shortCriticalText, future `notification.when`, text lines, tickerText,
     * and RemoteViews (headsUpContentView / bigContentView / contentView).
     * For Stopwatch/Recorder when an OEM hides the chronometer completely, anchors cleanly to
     * `postTimeMs` so elapsed time ticks live.
     * For Timer when only a static `MM:SS` / `HH:MM:SS` text is exposed, computes a live countdown
     * end timestamp so the countdown actually ticks.
     */
    fun extractClockInfo(
        context: Context,
        packageName: String,
        notification: Notification,
        kind: MirroredLiveKind,
        postTimeMs: Long,
        isPaused: Boolean,
        title: String,
        text: String,
        subText: String,
        bigText: String,
    ): ExtractedClockInfo {
        val nowWall = System.currentTimeMillis()
        val extras = notification.extras
        var usesChrono = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        var isCountDown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            extras?.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) == true
        } else {
            false
        }
        if (kind == MirroredLiveKind.TIMER) {
            isCountDown = true
        }

        val shortCritical = extras?.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
        val nowbarPrimary = extras?.getCharSequence("android.ongoingActivityNoti.nowbarPrimaryInfo")?.toString().orEmpty()
        val nowbarSecondary = extras?.getCharSequence("android.ongoingActivityNoti.secondaryInfo")?.toString().orEmpty()
        val textLinesJoined = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" ") { it?.toString().orEmpty() }
            .orEmpty()
        val ticker = notification.tickerText?.toString().orEmpty()

        val allTextCandidates = listOf(
            shortCritical,
            nowbarPrimary,
            nowbarSecondary,
            text,
            subText,
            bigText,
            textLinesJoined,
            ticker,
            title,
        ).filter { it.isNotBlank() }

        // For TIMER, reject any past `notification.when` (which is just the notification post time!)
        var baseWallMs = when {
            kind == MirroredLiveKind.TIMER -> {
                if (notification.`when` > nowWall + 500L) {
                    usesChrono = true
                    isCountDown = true
                    notification.`when`
                } else {
                    0L
                }
            }
            usesChrono && notification.`when` > 0L -> notification.`when`
            else -> 0L
        }

        // Scan known fields for explicit DURATION (rejecting clock end-times like "20:36" or "8:36 PM")
        var fallbackTime = allTextCandidates
            .firstNotNullOfOrNull { extractDurationToken(it, nowWall) }
            ?: ""

        // Also scan custom OEM extras for countdown target or remaining milliseconds (Samsung One UI, etc.)
        if (kind == MirroredLiveKind.TIMER && baseWallMs == 0L && extras != null) {
            val inferredEnd = scanExtrasForTimerEndMs(extras, nowWall)
            if (inferredEnd != null) {
                usesChrono = true
                isCountDown = true
                baseWallMs = inferredEnd
            }
        }

        // Collect ALL RemoteViews: Samsung Now Bar chronometerRemoteView FIRST, then standard views,
        // then any other RemoteViews bundled inside notification.extras!
        val viewsToInspect = ArrayList<RemoteViews>()
        if (extras != null) {
            @Suppress("DEPRECATION")
            (extras.get("android.ongoingActivityNoti.chronometerRemoteView") as? RemoteViews)?.let {
                viewsToInspect.add(it)
            }
            for (k in extras.keySet()) {
                if (k == "android.ongoingActivityNoti.chronometerRemoteView") continue
                @Suppress("DEPRECATION")
                (extras.get(k) as? RemoteViews)?.let { viewsToInspect.add(it) }
            }
        }
        @Suppress("DEPRECATION") notification.headsUpContentView?.let { viewsToInspect.add(it) }
        @Suppress("DEPRECATION") notification.bigContentView?.let { viewsToInspect.add(it) }
        @Suppress("DEPRECATION") notification.contentView?.let { viewsToInspect.add(it) }
        val remoteTexts = ArrayList<String>()
        for (rv in viewsToInspect) {
            val rvInfo = inspectRemoteViews(
                context = context,
                packageName = packageName,
                rv = rv,
                rejectPastChrono = kind == MirroredLiveKind.TIMER,
                nowWall = nowWall,
            )
            if (rvInfo.usesChronometer && rvInfo.baseTimeWallMs > 0L) {
                val isValidForKind = kind != MirroredLiveKind.TIMER || rvInfo.baseTimeWallMs > nowWall + 500L
                if (isValidForKind) {
                    usesChrono = true
                    baseWallMs = rvInfo.baseTimeWallMs
                    if (rvInfo.isCountDown || kind == MirroredLiveKind.TIMER) {
                        isCountDown = true
                    }
                    if (fallbackTime.isBlank() && rvInfo.fallbackTimeText.isNotBlank()) {
                        fallbackTime = extractDurationToken(rvInfo.fallbackTimeText, nowWall) ?: ""
                    }
                    break
                }
            } else if (rvInfo.fallbackTimeText.isNotBlank()) {
                remoteTexts.add(rvInfo.fallbackTimeText)
                if (fallbackTime.isBlank()) {
                    extractDurationToken(rvInfo.fallbackTimeText, nowWall)?.let { fallbackTime = it }
                }
            }
        }

        // If Timer has an explicit wall-clock end-time phrase ("Finaliza a las 20:36", "8:36 PM"),
        // convert it into the real future epoch timestamp instead of treating 20:36 as 20m36s!
        if (kind == MirroredLiveKind.TIMER && !isPaused && baseWallMs == 0L) {
            val endCandidates = allTextCandidates + remoteTexts
            val parsedEndWall = endCandidates.firstNotNullOfOrNull { parseEndClockTimeToWallMs(it, nowWall) }
            if (parsedEndWall != null && parsedEndWall > nowWall + 500L) {
                usesChrono = true
                isCountDown = true
                baseWallMs = parsedEndWall
            }
        }

        // If Timer still lacks a target timestamp but gave us a real DURATION string ("00:05:00", "4 min 32 s"),
        // tick down live from nowWall + duration!
        if (kind == MirroredLiveKind.TIMER && !isPaused && baseWallMs == 0L && fallbackTime.isNotBlank()) {
            val parsedMs = parseTimeTokenToMs(fallbackTime)
            if (parsedMs != null && parsedMs > 0L) {
                usesChrono = true
                isCountDown = true
                baseWallMs = nowWall + parsedMs
            }
        }

        // Reliable fallback for Stopwatch / Recorder when OEM hides Chronometer
        if ((kind == MirroredLiveKind.STOPWATCH || kind == MirroredLiveKind.RECORDER) &&
            !isPaused && baseWallMs == 0L
        ) {
            val parsedElapsed = if (fallbackTime.isNotBlank()) parseTimeTokenToMs(fallbackTime) else null
            usesChrono = true
            isCountDown = false
            baseWallMs = when {
                parsedElapsed != null && parsedElapsed >= 0L -> nowWall - parsedElapsed
                postTimeMs > 0L && postTimeMs <= nowWall -> postTimeMs
                else -> nowWall
            }
        }

        if (kind == MirroredLiveKind.TIMER) {
            android.util.Log.d(
                "StatusTimer",
                "pkg=$packageName rvCount=${viewsToInspect.size} nowbarP='$nowbarPrimary' nowbarS='$nowbarSecondary' " +
                    "showChrono=$usesChrono resolvedBase=$baseWallMs " +
                    "remSec=${if (baseWallMs > nowWall) (baseWallMs - nowWall) / 1000 else -1} " +
                    "fallback='$fallbackTime'",
            )
        }

        return ExtractedClockInfo(
            usesChronometer = usesChrono,
            isCountDown = isCountDown,
            baseTimeWallMs = baseWallMs,
            fallbackTimeText = fallbackTime,
        )
    }

    private fun extractDurationToken(text: String, nowWall: Long): String? {
        if (text.isBlank()) return null
        // 1. Always accept explicit 3-part HH:MM:SS (e.g. 00:05:00)
        timeRegex.findAll(text).forEach { match ->
            val hasThird = match.groupValues.getOrNull(3)?.isNotEmpty() == true
            if (hasThird) {
                return "${match.groupValues[1]}:${match.groupValues[2]}:${match.groupValues[3]}"
            }
        }
        // 2. Always accept explicit duration words ("4 min 30 s", "45 s", "1 h 5 min")
        hmsWordsRegex.find(text)?.let { match ->
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            val s = match.groupValues[3].toLongOrNull() ?: 0L
            return if (h > 0L) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }
        hmOnlyWordsRegex.find(text)?.let { match ->
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            if (h > 0L || m > 0L) {
                return if (h > 0L) "%02d:%02d:00".format(h, m) else "%02d:00".format(m)
            }
        }
        // 3. Reject wall-clock end-time phrases ("a las 20:36", "8:36 PM", "termina 20:36")
        if (endTimePrefixRegex.containsMatchIn(text)) {
            return null
        }
        // 4. Bare XX:YY: reject if it matches current wall-clock hour:minute (within ±1 min)
        val cal = Calendar.getInstance().apply { timeInMillis = nowWall }
        val nowHour = cal.get(Calendar.HOUR_OF_DAY)
        val nowHour12 = if (cal.get(Calendar.HOUR) == 0) 12 else cal.get(Calendar.HOUR)
        val nowMin = cal.get(Calendar.MINUTE)
        timeRegex.find(text)?.let { match ->
            val a = match.groupValues[1].toIntOrNull() ?: return null
            val b = match.groupValues[2].toIntOrNull() ?: return null
            val looksLikeCurrentClock = (a == nowHour || a == nowHour12) && abs(b - nowMin) <= 1
            if (looksLikeCurrentClock) return null
            return "%02d:%02d".format(a, b)
        }
        return null
    }

    private fun parseEndClockTimeToWallMs(text: String, nowWall: Long): Long? {
        if (!endTimePrefixRegex.containsMatchIn(text)) return null
        val match = endTimeClockRegex.find(text) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val meridiem = match.groupValues.getOrNull(3)?.lowercase(Locale.ROOT).orEmpty()
        if (minute !in 0..59 || hour !in 0..23) return null

        val hasAm = meridiem.contains('a')
        val hasPm = meridiem.contains('p')
        if (hasPm && hour in 1..11) hour += 12
        if (hasAm && hour == 12) hour = 0

        val target = Calendar.getInstance().apply {
            timeInMillis = nowWall
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= nowWall + 500L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        val deltaMs = target.timeInMillis - nowWall
        return if (deltaMs in 1_000L..(24L * 3_600_000L)) target.timeInMillis else null
    }

    private fun scanExtrasForTimerEndMs(extras: android.os.Bundle, nowWall: Long): Long? = runCatching {
        val maxWindow = 24L * 3_600_000L
        val nowElapsed = SystemClock.elapsedRealtime()
        for (key in extras.keySet()) {
            val lk = key.lowercase(Locale.ROOT)
            @Suppress("DEPRECATION")
            val v = extras.get(key)
            val num = when (v) {
                is Long -> v
                is Int -> v.toLong()
                else -> continue
            }
            if (num <= 0L) continue
            // Absolute wall-clock future timestamp (e.g. endTime / finishTime / alertTime / when)
            if ((lk.contains("end") || lk.contains("finish") || lk.contains("expire") ||
                    lk.contains("target") || lk.contains("alarm") || lk.contains("when") ||
                    lk.contains("base")) &&
                num in (nowWall + 1_000L)..(nowWall + maxWindow)
            ) {
                return@runCatching num
            }
            // ElapsedRealtime-based future timestamp (e.g. Chronometer base)
            if ((lk.contains("base") || lk.contains("elapsed") || lk.contains("end")) &&
                num in (nowElapsed + 1_000L)..(nowElapsed + maxWindow)
            ) {
                return@runCatching nowWall + (num - nowElapsed)
            }
            // Remaining duration in milliseconds
            if ((lk.contains("remain") || lk.contains("left") || lk.contains("duration") ||
                    lk.contains("millis")) &&
                num in 1_000L..maxWindow
            ) {
                return@runCatching nowWall + num
            }
        }
        null
    }.getOrNull()

    private fun inspectRemoteViews(
        context: Context,
        packageName: String,
        rv: RemoteViews,
        rejectPastChrono: Boolean,
        nowWall: Long,
    ): ExtractedClockInfo {
        var foundChrono = false
        var chronoCountDown = false
        var chronoBaseWallMs = 0L
        var firstTimeText = ""

        val inflateContext = runCatching {
            context.createPackageContext(packageName, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrDefault(context)

        val applied = runCatching {
            rv.apply(inflateContext, FrameLayout(inflateContext))
        }.getOrElse { err ->
            android.util.Log.w("StatusTimer", "rv.apply(pkgCtx) failed: ${err.javaClass.simpleName}: ${err.message}")
            runCatching { rv.apply(context, FrameLayout(context)) }.getOrElse { err2 ->
                android.util.Log.w("StatusTimer", "rv.apply(appCtx) failed: ${err2.javaClass.simpleName}: ${err2.message}")
                null
            }
        }

        if (applied != null) {
            val queue = ArrayDeque<View>()
            queue.add(applied)
            val nowElapsed = SystemClock.elapsedRealtime()

            while (queue.isNotEmpty()) {
                val view = queue.removeFirst()
                if (view is Chronometer && !foundChrono) {
                    val baseElapsed = view.base
                    if (baseElapsed > 0L) {
                        val candidateWall = nowWall + (baseElapsed - nowElapsed)
                        if (!rejectPastChrono || candidateWall > nowWall + 500L) {
                            foundChrono = true
                            chronoBaseWallMs = candidateWall
                            chronoCountDown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                view.isCountDown
                            } else {
                                false
                            }
                        }
                    }
                    val txt = view.text?.toString().orEmpty()
                    if (firstTimeText.isBlank() && txt.isNotBlank()) {
                        firstTimeText = txt.trim()
                    }
                } else if (view is TextView && firstTimeText.isBlank()) {
                    val txt = view.text?.toString().orEmpty()
                    if (timeRegex.containsMatchIn(txt) || hmsWordsRegex.containsMatchIn(txt)) {
                        firstTimeText = txt.trim()
                    }
                }

                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) {
                        queue.add(view.getChildAt(i))
                    }
                }
            }
        }

        return ExtractedClockInfo(
            usesChronometer = foundChrono,
            isCountDown = chronoCountDown,
            baseTimeWallMs = chronoBaseWallMs,
            fallbackTimeText = firstTimeText,
        )
    }

    fun isPausedHeuristic(title: String, text: String, actions: List<MirroredNotificationAction>): Boolean {
        val combined = "$title $text".lowercase(Locale.ROOT)
        if (pausedWords.any { combined.contains(it) }) return true
        val labels = actions.map { it.label.lowercase(Locale.ROOT) }
        val hasResume = labels.any { lbl -> resumeActionWords.any { lbl.contains(it) } }
        val hasPause = labels.any { lbl -> pauseActionWords.any { lbl.contains(it) } }
        return hasResume && !hasPause
    }

    fun extractActions(key: String, notification: Notification): List<MirroredNotificationAction> {
        val raw = notification.actions ?: return emptyList()
        return raw.mapIndexedNotNull { idx, action ->
            val intent = action.actionIntent ?: return@mapIndexedNotNull null
            val label = action.title?.toString()?.trim().orEmpty()
            MirroredNotificationAction(
                id = "${key}_act_$idx",
                label = label,
                actionIntent = intent,
            )
        }.take(3)
    }

    fun extractTimeToken(text: String): String? {
        timeRegex.find(text)?.let { match ->
            val a = match.groupValues[1]
            val b = match.groupValues[2]
            val c = match.groupValues.getOrNull(3).orEmpty()
            return if (c.isNotEmpty()) "$a:$b:$c" else "$a:$b"
        }
        hmsWordsRegex.find(text)?.let { match ->
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            val s = match.groupValues[3].toLongOrNull() ?: 0L
            return if (h > 0L) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }
        return null
    }

    private fun parseTimeTokenToMs(token: String): Long? {
        val match = timeRegex.find(token) ?: return null
        val a = match.groupValues[1].toLongOrNull() ?: return null
        val b = match.groupValues[2].toLongOrNull() ?: return null
        val c = match.groupValues.getOrNull(3)?.toLongOrNull()
        val totalSeconds = if (c != null) {
            a * 3600L + b * 60L + c
        } else {
            a * 60L + b
        }
        return totalSeconds * 1000L
    }

    private fun tryLaunchSamsungClockTab(context: Context, tabIndex: Int): Boolean {
        val intent = Intent().apply {
            setClassName(
                "com.sec.android.app.clockpackage",
                "com.sec.android.app.clockpackage.ClockPackage",
            )
            putExtra("clockpackage.select.tab", tabIndex)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun openSystemClockTimer(context: Context) {
        val showTimers = Intent(AlarmClock.ACTION_SHOW_TIMERS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(showTimers); true }.getOrDefault(false)) return
        // Samsung Clock fallback targeting Timer tab (3)
        if (tryLaunchSamsungClockTab(context, 3)) return
        openSystemClockApp(context)
    }

    fun openSystemClockStopwatch(context: Context) {
        // Samsung Clock targeting Stopwatch tab (2) before generic launcher
        if (tryLaunchSamsungClockTab(context, 2)) return
        openSystemClockApp(context)
    }

    fun openSystemClockApp(context: Context) {
        val candidates = listOf(
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock",
            "com.oneplus.deskclock",
            "com.coloros.alarmclock",
        )
        for (pkg in candidates) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null) {
                if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return
            }
        }
        val fallback = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }

    fun openSystemRecorderApp(context: Context) {
        val candidates = listOf(
            "com.sec.android.app.voicenote",
            "com.google.android.apps.recorder",
            "com.android.soundrecorder",
            "com.oneplus.soundrecorder",
            "com.coloros.soundrecorder",
        )
        for (pkg in candidates) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null) {
                if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return
            }
        }
        val intent = Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}

@Composable
internal fun rememberLiveChronometerText(payload: MirroredLivePayload): String {
    var nowMs by remember(payload.key, payload.baseTimeWallMs, payload.isPaused) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(payload.key, payload.baseTimeWallMs, payload.isPaused, payload.usesChronometer) {
        if (payload.usesChronometer && !payload.isPaused && payload.baseTimeWallMs > 0L) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(500L)
            }
        }
    }
    return if (payload.usesChronometer && !payload.isPaused && payload.baseTimeWallMs > 0L) {
        val diffMs = if (payload.isCountDown) {
            (payload.baseTimeWallMs - nowMs).coerceAtLeast(0L)
        } else {
            (nowMs - payload.baseTimeWallMs).coerceAtLeast(0L)
        }
        formatMirroredTime(diffMs)
    } else if (payload.kind == MirroredLiveKind.TIMER) {
        payload.fallbackTimeText
    } else {
        payload.fallbackTimeText
            .ifBlank { LiveNotificationClassifier.extractTimeToken(payload.subtitle).orEmpty() }
            .ifBlank { LiveNotificationClassifier.extractTimeToken(payload.title).orEmpty() }
            .ifBlank { "" }
    }
}

internal fun formatMirroredTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        "%02d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}

private enum class ActionRole {
    PLAY_PAUSE,
    LAP_FLAG,
    STOP_SAVE,
    RESET,
    CLOSE,
}

private fun classifyActionRole(
    label: String,
    kind: MirroredLiveKind,
    index: Int,
    alreadyHasFlag: Boolean,
    alreadyHasPlayPause: Boolean,
): ActionRole {
    val l = label.lowercase(Locale.ROOT)
    return when {
        l.contains("parcial") || l.contains("vuelta") || l.contains("lap") ||
            l.contains("split") || l.contains("marca") -> ActionRole.LAP_FLAG

        l.contains("reanud") || l.contains("continu") || l.contains("resume") ||
            l.contains("play") || l.contains("iniciar") || l.contains("start") ||
            l.contains("seguir") || l.contains("paus") || l.contains("pause") ||
            l.contains("suspend") -> ActionRole.PLAY_PAUSE

        l.contains("restablec") || l.contains("reinic") || l.contains("reset") ||
            l.contains("cero") || l.contains("borrar") || l.contains("clear") -> ActionRole.RESET

        l.contains("deten") || l.contains("parar") || l.contains("stop") ||
            l.contains("guard") || l.contains("save") || l.contains("finaliz") -> {
            // On Samsung Clock Stopwatch/Timer, "Detener" pauses/stops rather than lap-flags
            if (kind == MirroredLiveKind.RECORDER) ActionRole.STOP_SAVE else ActionRole.PLAY_PAUSE
        }

        l.contains("cancel") || l.contains("descart") || l.contains("cerrar") ||
            l.contains("dismiss") || l.contains("delete") || l.contains("elimin") -> ActionRole.CLOSE

        // Deduplicated positional fallback — NEVER emit two Flags!
        kind == MirroredLiveKind.STOPWATCH -> when {
            !alreadyHasPlayPause -> ActionRole.PLAY_PAUSE
            !alreadyHasFlag -> ActionRole.LAP_FLAG
            else -> ActionRole.RESET
        }
        kind == MirroredLiveKind.TIMER -> when {
            !alreadyHasPlayPause -> ActionRole.PLAY_PAUSE
            else -> ActionRole.CLOSE
        }
        else -> when {
            !alreadyHasPlayPause -> ActionRole.PLAY_PAUSE
            else -> ActionRole.STOP_SAVE
        }
    }
}

private data class ResolvedButton(
    val action: MirroredNotificationAction,
    val role: ActionRole,
    val icon: ImageVector,
    val isPrimary: Boolean,
)

private fun resolveButtons(payload: MirroredLivePayload): List<ResolvedButton> {
    var seenFlag = false
    var seenPlayPause = false
    val mapped = payload.actions.mapIndexed { idx, action ->
        val role = classifyActionRole(
            label = action.label,
            kind = payload.kind,
            index = idx,
            alreadyHasFlag = seenFlag,
            alreadyHasPlayPause = seenPlayPause,
        )
        if (role == ActionRole.LAP_FLAG) seenFlag = true
        if (role == ActionRole.PLAY_PAUSE) seenPlayPause = true

        val icon = when (role) {
            ActionRole.PLAY_PAUSE -> if (payload.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
            ActionRole.LAP_FLAG -> Icons.Rounded.Flag
            ActionRole.STOP_SAVE -> Icons.Rounded.Stop
            ActionRole.RESET -> Icons.Rounded.Refresh
            ActionRole.CLOSE -> Icons.Rounded.Close
        }
        ResolvedButton(
            action = action,
            role = role,
            icon = icon,
            isPrimary = role == ActionRole.PLAY_PAUSE,
        )
    }

    // For Recorder: show Pause/Resume, optional Discard (if provided), and Stop/Save buttons
    return if (payload.kind == MirroredLiveKind.RECORDER) {
        val pauseBtn = mapped.firstOrNull { it.role == ActionRole.PLAY_PAUSE }
        val discardBtn = mapped.firstOrNull { it.role == ActionRole.CLOSE }
        val saveBtn = mapped.firstOrNull { it.role == ActionRole.STOP_SAVE }
            ?: mapped.firstOrNull { it != pauseBtn && it != discardBtn }
        listOfNotNull(pauseBtn, discardBtn, saveBtn)
    } else {
        // For Stopwatch/Timer: ensure Pause/Play comes cleanly alongside Flag/Reset
        mapped.take(3)
    }
}

@StringRes
private fun cleanStatusSubtitleRes(payload: MirroredLivePayload, clockText: String): Int? {
    val rawTitle = payload.title.trim()
    val redundantNames = listOf(
        "temporizador", "timer", "cronómetro", "cronometro", "stopwatch",
        "grabadora", "grabación", "grabacion", "reloj", "clock", "voice recorder",
    )
    val isRedundant = rawTitle.isBlank() ||
        redundantNames.any { rawTitle.lowercase(Locale.ROOT) == it } ||
        rawTitle == clockText

    if (!isRedundant) return null
    return when (payload.kind) {
        MirroredLiveKind.TIMER -> if (payload.isPaused) R.string.live_paused else R.string.live_countdown
        MirroredLiveKind.STOPWATCH -> if (payload.isPaused) R.string.live_paused else R.string.live_running
        MirroredLiveKind.RECORDER -> if (payload.isPaused) R.string.live_paused else R.string.live_recording
    }
}

@Composable
internal fun MirroredLiveCardContent(
    payload: MirroredLivePayload,
    showWaveform: Boolean,
    onOpenApp: () -> Unit,
    onTriggerAction: (MirroredNotificationAction) -> Unit,
    onInteract: () -> Unit,
) {
    val colors = LocalIslandColors.current
    val clockText = rememberLiveChronometerText(payload)
    val statusLabelRes = cleanStatusSubtitleRes(payload, clockText)
    val statusLabel = statusLabelRes?.let { stringResource(it) } ?: payload.title.trim()
    val buttons = remember(payload.key, payload.actions, payload.isPaused, payload.kind) {
        resolveButtons(payload)
    }

    val phase = if (showWaveform && !payload.isPaused) {
        val infinite = rememberInfiniteTransition(label = "liveVoiceWave")
        val value by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "liveWavePhase",
        )
        value
    } else {
        0f
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    onInteract()
                    onOpenApp()
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (payload.isPaused) colors.onSurfaceMuted else colors.accentOnSurface,
                            ),
                    )
                    Text(
                        text = statusLabel,
                        color = if (payload.isPaused) colors.onSurfaceMuted else colors.accentOnSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = clockText.ifBlank {
                        if (payload.kind == MirroredLiveKind.TIMER) {
                            stringResource(R.string.live_active)
                        } else {
                            "00:00"
                        }
                    },
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-0.5).sp,
                    ),
                    color = colors.onSurface,
                    fontSize = if (showWaveform) 25.sp else 29.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val extra = payload.subtitle.trim()
                if (extra.isNotBlank() && extra != clockText &&
                    !extra.equals(payload.title, ignoreCase = true) &&
                    !extra.equals(statusLabel, ignoreCase = true)
                ) {
                    Text(
                        text = extra,
                        color = colors.onSurfaceMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (showWaveform) {
                Row(
                    modifier = Modifier.height(34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                ) {
                    val barCount = 18
                    for (i in 0 until barCount) {
                        val centerDist = abs(i - (barCount - 1) * 0.5f) / ((barCount - 1) * 0.5f)
                        val envelope = (1f - centerDist * 0.52f).coerceIn(0.45f, 1f)
                        val heightFraction = if (payload.isPaused) {
                            0.14f + 0.08f * envelope
                        } else {
                            val w1 = abs(sin(phase + i * 0.50f))
                            val w2 = abs(sin(phase * 1.75f - i * 0.85f))
                            ((0.18f + 0.82f * (0.62f * w1 + 0.38f * w2)) * envelope).coerceIn(0.16f, 1f)
                        }
                        Box(
                            modifier = Modifier
                                .width(2.6.dp)
                                .height((30f * heightFraction).dp)
                                .clip(CircleShape)
                                .background(
                                    if (payload.isPaused) {
                                        colors.onSurfaceSubtle
                                    } else {
                                        colors.accentOnSurface.copy(alpha = 0.72f + 0.28f * heightFraction)
                                    },
                                ),
                        )
                    }
                }
            } else if (buttons.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    buttons.forEach { btn ->
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (btn.isPrimary) colors.accent else colors.chipBackground)
                                .clickable {
                                    onInteract()
                                    onTriggerAction(btn.action)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = btn.icon,
                                contentDescription = btn.action.label.ifBlank {
                                    statusLabelRes?.let { stringResource(it) }
                                        ?: stringResource(R.string.live_stop)
                                },
                                tint = if (btn.isPrimary) colors.onAccent else colors.onSurface,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }

        // Recorder strictly shows ONLY Pause/Resume + Stop/Save (square) below waveform
        if (showWaveform && buttons.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                buttons.forEach { btn ->
                    val label = when (btn.role) {
                        ActionRole.PLAY_PAUSE -> stringResource(
                            if (payload.isPaused) R.string.live_resume else R.string.live_pause,
                        )
                        ActionRole.STOP_SAVE -> stringResource(R.string.live_save)
                        ActionRole.CLOSE -> btn.action.label.ifBlank {
                            stringResource(R.string.notification_dismiss)
                        }
                        else -> btn.action.label.ifBlank { stringResource(R.string.live_stop) }
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (btn.isPrimary) colors.chipBackground else colors.accent)
                            .clickable {
                                onInteract()
                                onTriggerAction(btn.action)
                            }
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = btn.icon,
                            contentDescription = label,
                            tint = if (btn.isPrimary) colors.onSurface else colors.onAccent,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            color = if (btn.isPrimary) colors.onSurface else colors.onAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
