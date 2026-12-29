package com.statusisland.app.features.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerPauseFallbackTest {

    @Test
    fun `keeps captured remaining time when paused notification resets text to initial duration`() {
        val result = resolvePausedTimerDisplayText(
            incomingFallbackText = "01:17",
            capturedRemainingMs = 59_000L,
        )
        assertEquals("00:59", result)
    }

    @Test
    fun `keeps captured remaining time when paused notification has blank text`() {
        val result = resolvePausedTimerDisplayText(
            incomingFallbackText = "",
            capturedRemainingMs = 59_400L,
        )
        assertEquals("00:59", result)
    }

    @Test
    fun `preserves incoming text when notification actually matches paused remaining time`() {
        val result = resolvePausedTimerDisplayText(
            incomingFallbackText = "00:59",
            capturedRemainingMs = 58_500L,
        )
        assertEquals("00:59", result)
    }

    @Test
    fun `falls back to incoming text when no running countdown was captured`() {
        val result = resolvePausedTimerDisplayText(
            incomingFallbackText = "01:17",
            capturedRemainingMs = null,
        )
        assertEquals("01:17", result)
    }
}
