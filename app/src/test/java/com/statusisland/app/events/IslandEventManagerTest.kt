package com.statusisland.app.events

import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandPayload
import com.statusisland.app.island.IslandPresentation
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private data class TestPayload(val label: String) : IslandPayload

private class FakeFeatureModule(
    override val featureId: FeatureId,
) : IslandFeatureModule {
    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    var started: Boolean = false
        private set

    override fun start() {
        started = true
    }

    override fun stop() {
        started = false
        _events.value = emptyList()
    }

    fun emit(list: List<IslandEvent>) {
        _events.value = list
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class IslandEventManagerTest {

    @Test
    fun `prioritizes higher priority events and starts only enabled modules`() = runTest(UnconfinedTestDispatcher()) {
        val currentTime = 1_000L
        val settings = MutableStateFlow(
            IslandSettings(
                isIslandEnabled = true,
                enabledFeatures = setOf(FeatureId.MEDIA, FeatureId.TIMER),
            ),
        )
        val media = FakeFeatureModule(FeatureId.MEDIA)
        val timer = FakeFeatureModule(FeatureId.TIMER)
        val notif = FakeFeatureModule(FeatureId.NOTIFICATIONS)

        val manager = IslandEventManager(
            scope = backgroundScope,
            settingsFlow = settings,
            modules = listOf(media, timer, notif),
            nowMs = { currentTime },
        )
        manager.start()

        assertTrue(media.started)
        assertTrue(timer.started)
        assertFalse(notif.started)

        media.emit(
            listOf(
                IslandEvent(
                    id = "media_1",
                    featureId = FeatureId.MEDIA,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 1_000L,
                    isOngoing = true,
                    payload = TestPayload("Music"),
                ),
            ),
        )
        timer.emit(
            listOf(
                IslandEvent(
                    id = "timer_1",
                    featureId = FeatureId.TIMER,
                    priority = IslandPriority.HIGH,
                    timestampMs = 1_001L,
                    isOngoing = true,
                    payload = TestPayload("Timer"),
                ),
            ),
        )
        runCurrent()

        val ui = manager.uiState.value
        assertEquals(2, ui.activeEvents.size)
        assertEquals("timer_1", ui.primaryEvent?.id)

        manager.selectNextEvent()
        assertEquals("media_1", manager.uiState.value.primaryEvent?.id)

        manager.stop()
    }

    @Test
    fun `queues transient notification during expanded user interaction and promotes on collapse`() =
        runTest(UnconfinedTestDispatcher()) {
            val currentTime = 10_000L
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    autoCollapseEnabled = false,
                    keepExpandedOnInteraction = true,
                    enabledFeatures = FeatureId.entries.toSet(),
                ),
            )
            val media = FakeFeatureModule(FeatureId.MEDIA)
            val notif = FakeFeatureModule(FeatureId.NOTIFICATIONS)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(media, notif),
                nowMs = { currentTime },
            )
            manager.start()

            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 10_000L,
                        isOngoing = true,
                        payload = TestPayload("Track"),
                    ),
                ),
            )
            runCurrent()

            manager.expand()
            assertEquals(IslandPresentation.EXPANDED, manager.uiState.value.presentation)

            // Incoming low-priority transient notification should queue instead of hijacking
            notif.emit(
                listOf(
                    IslandEvent(
                        id = "notif_1",
                        featureId = FeatureId.NOTIFICATIONS,
                        priority = IslandPriority.LOW,
                        timestampMs = 10_500L,
                        isOngoing = false,
                        expiresAtMs = 20_000L,
                        isTransientAlert = true,
                        payload = TestPayload("Chat"),
                    ),
                ),
            )
            runCurrent()

            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)
            assertEquals(1, manager.uiState.value.queuedCount)

            manager.collapse()
            runCurrent()

            assertEquals("notif_1", manager.uiState.value.primaryEvent?.id)
            assertEquals(0, manager.uiState.value.queuedCount)

            manager.stop()
        }

    @Test
    fun `critical event preempts expanded interaction immediately`() = runTest(UnconfinedTestDispatcher()) {
        val currentTime = 5_000L
        val settings = MutableStateFlow(
            IslandSettings(
                isIslandEnabled = true,
                autoCollapseEnabled = false,
            ),
        )
        val media = FakeFeatureModule(FeatureId.MEDIA)
        val calls = FakeFeatureModule(FeatureId.CALLS)

        val manager = IslandEventManager(
            scope = backgroundScope,
            settingsFlow = settings,
            modules = listOf(media, calls),
            nowMs = { currentTime },
        )
        manager.start()

        media.emit(
            listOf(
                IslandEvent(
                    id = "media_1",
                    featureId = FeatureId.MEDIA,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 5_000L,
                    isOngoing = true,
                    payload = TestPayload("Track"),
                ),
            ),
        )
        runCurrent()
        manager.expand()

        calls.emit(
            listOf(
                IslandEvent(
                    id = "call_active",
                    featureId = FeatureId.CALLS,
                    priority = IslandPriority.CRITICAL,
                    timestampMs = 5_200L,
                    isOngoing = true,
                    isTransientAlert = true,
                    payload = TestPayload("Call"),
                ),
            ),
        )
        runCurrent()

        assertEquals("call_active", manager.uiState.value.primaryEvent?.id)
        manager.stop()
    }

    @Test
    fun `auto collapse closes expanded panel after configured delay`() = runTest(UnconfinedTestDispatcher()) {
        val currentTime = 1_000L
        val settings = MutableStateFlow(
            IslandSettings(
                isIslandEnabled = true,
                autoCollapseEnabled = true,
                autoCollapseDelayMs = 3_000L,
            ),
        )
        val media = FakeFeatureModule(FeatureId.MEDIA)

        val manager = IslandEventManager(
            scope = backgroundScope,
            settingsFlow = settings,
            modules = listOf(media),
            nowMs = { currentTime },
        )
        manager.start()

        media.emit(
            listOf(
                IslandEvent(
                    id = "media_1",
                    featureId = FeatureId.MEDIA,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 1_000L,
                    isOngoing = true,
                    payload = TestPayload("Track"),
                ),
            ),
        )
        runCurrent()

        manager.expand()
        assertEquals(IslandPresentation.EXPANDED, manager.uiState.value.presentation)

        advanceTimeBy(3_100L)
        runCurrent()

        assertEquals(IslandPresentation.COLLAPSED, manager.uiState.value.presentation)
        manager.stop()
    }

    @Test
    fun `dismissing event removes it from active list`() = runTest(UnconfinedTestDispatcher()) {
        val settings = MutableStateFlow(
            IslandSettings(
                isIslandEnabled = true,
                enabledFeatures = FeatureId.entries.toSet(),
            ),
        )
        val notif = FakeFeatureModule(FeatureId.NOTIFICATIONS)

        val manager = IslandEventManager(
            scope = backgroundScope,
            settingsFlow = settings,
            modules = listOf(notif),
            nowMs = { 1_000L },
        )
        manager.start()

        notif.emit(
            listOf(
                IslandEvent(
                    id = "notif_1",
                    featureId = FeatureId.NOTIFICATIONS,
                    priority = IslandPriority.LOW,
                    timestampMs = 1_000L,
                    isOngoing = false,
                    payload = TestPayload("Msg"),
                ),
            ),
        )
        runCurrent()
        assertEquals("notif_1", manager.uiState.value.primaryEvent?.id)

        manager.dismissEvent("notif_1")
        assertNull(manager.uiState.value.primaryEvent)
        manager.stop()
    }

    @Test
    fun `hideTemporarily hides active island until a new trigger activates`() = runTest(UnconfinedTestDispatcher()) {
        val settings = MutableStateFlow(
            IslandSettings(
                isIslandEnabled = true,
                enabledFeatures = FeatureId.entries.toSet(),
            ),
        )
        val media = FakeFeatureModule(FeatureId.MEDIA)
        val flashlight = FakeFeatureModule(FeatureId.FLASHLIGHT)

        val manager = IslandEventManager(
            scope = backgroundScope,
            settingsFlow = settings,
            modules = listOf(media, flashlight),
            nowMs = { 1_000L },
        )
        manager.start()

        media.emit(
            listOf(
                IslandEvent(
                    id = "media_1",
                    featureId = FeatureId.MEDIA,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 1_000L,
                    isOngoing = true,
                    payload = TestPayload("Playing"),
                ),
            ),
        )
        runCurrent()
        assertEquals("media_1", manager.uiState.value.primaryEvent?.id)

        manager.hideTemporarily()
        assertNull(manager.uiState.value.primaryEvent)

        // Progress tick with same timestampMs keeps island hidden
        media.emit(
            listOf(
                IslandEvent(
                    id = "media_1",
                    featureId = FeatureId.MEDIA,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 1_000L,
                    isOngoing = true,
                    payload = TestPayload("Playing tick"),
                ),
            ),
        )
        runCurrent()
        assertNull(manager.uiState.value.primaryEvent)

        // New trigger restores the island
        flashlight.emit(
            listOf(
                IslandEvent(
                    id = "flashlight_active",
                    featureId = FeatureId.FLASHLIGHT,
                    priority = IslandPriority.MEDIUM,
                    timestampMs = 2_000L,
                    isOngoing = true,
                    payload = TestPayload("Torch ON"),
                ),
            ),
        )
        runCurrent()
        assertEquals("flashlight_active", manager.uiState.value.primaryEvent?.id)
        assertEquals(2, manager.uiState.value.activeEvents.size)

        manager.stop()
    }

    @Test
    fun `openStack shows stacked presentation and selectEventAndExpand focuses chosen card`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    autoCollapseEnabled = false,
                    enabledFeatures = FeatureId.entries.toSet(),
                ),
            )
            val media = FakeFeatureModule(FeatureId.MEDIA)
            val battery = FakeFeatureModule(FeatureId.BATTERY)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(media, battery),
                nowMs = { 1_000L },
            )
            manager.start()

            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 1_000L,
                        isOngoing = true,
                        payload = TestPayload("Song"),
                    ),
                ),
            )
            battery.emit(
                listOf(
                    IslandEvent(
                        id = "battery_charging",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 1_100L,
                        isOngoing = true,
                        payload = TestPayload("Charging"),
                    ),
                ),
            )
            runCurrent()

            manager.openStack()
            assertEquals(IslandPresentation.STACKED, manager.uiState.value.presentation)
            assertEquals(2, manager.uiState.value.activeEvents.size)

            manager.selectEventAndExpand("media_1")
            assertEquals(IslandPresentation.EXPANDED, manager.uiState.value.presentation)
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)

            manager.stop()
        }

    @Test
    fun `dismissed ongoing charging event stays hidden until replugged with new timestamp`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    enabledFeatures = FeatureId.entries.toSet(),
                ),
            )
            val battery = FakeFeatureModule(FeatureId.BATTERY)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(battery),
                nowMs = { 1_000L },
            )
            manager.start()

            battery.emit(
                listOf(
                    IslandEvent(
                        id = "battery_charging",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 5_000L,
                        isOngoing = true,
                        payload = TestPayload("Charging 50%"),
                    ),
                ),
            )
            runCurrent()
            assertEquals("battery_charging", manager.uiState.value.primaryEvent?.id)

            // User presses X or swipes up to dismiss manually
            manager.hideTemporarily()
            assertNull(manager.uiState.value.primaryEvent)
            assertTrue(manager.uiState.value.isHiddenByUser)

            // Percentage updates during same charging session keep same timestampMs
            battery.emit(
                listOf(
                    IslandEvent(
                        id = "battery_charging",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 5_000L,
                        isOngoing = true,
                        payload = TestPayload("Charging 51%"),
                    ),
                ),
            )
            runCurrent()
            assertNull(manager.uiState.value.primaryEvent)

            // Unplugging and replugging emits a new charging session timestamp
            battery.emit(
                listOf(
                    IslandEvent(
                        id = "battery_charging",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 9_000L,
                        isOngoing = true,
                        payload = TestPayload("Charging 51% replug"),
                    ),
                ),
            )
            runCurrent()
            assertEquals("battery_charging", manager.uiState.value.primaryEvent?.id)
            assertFalse(manager.uiState.value.isHiddenByUser)

            manager.stop()
        }

    @Test
    fun `hideTemporarily marks idle island hidden until showIsland or new trigger`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    showWhenIdle = true,
                    enabledFeatures = FeatureId.entries.toSet(),
                ),
            )
            val media = FakeFeatureModule(FeatureId.MEDIA)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(media),
                nowMs = { 1_000L },
            )
            manager.start()

            assertFalse(manager.uiState.value.isHiddenByUser)
            manager.hideTemporarily()
            assertTrue(manager.uiState.value.isHiddenByUser)

            manager.showIsland()
            assertFalse(manager.uiState.value.isHiddenByUser)

            manager.stop()
        }

    @Test
    fun `dismissEvent removes only target pill, promotes neighbor, and stays dismissed until new trigger`() =
        runTest(UnconfinedTestDispatcher()) {
            var currentTime = 1_000L
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    autoCollapseEnabled = false,
                    enabledFeatures = FeatureId.entries.toSet(),
                ),
            )
            val media = FakeFeatureModule(FeatureId.MEDIA)
            val flashlight = FakeFeatureModule(FeatureId.FLASHLIGHT)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(media, flashlight),
                nowMs = { currentTime },
            )
            manager.start()

            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 1_000L,
                        isOngoing = true,
                        payload = TestPayload("Music"),
                    ),
                ),
            )
            flashlight.emit(
                listOf(
                    IslandEvent(
                        id = "flash_1",
                        featureId = FeatureId.FLASHLIGHT,
                        priority = IslandPriority.HIGH,
                        timestampMs = 2_000L,
                        isOngoing = true,
                        payload = TestPayload("Flash"),
                    ),
                ),
            )
            runCurrent()
            manager.expand()
            assertEquals("flash_1", manager.uiState.value.primaryEvent?.id)

            // Dismissing primary promotes the neighbor and keeps expanded open
            manager.dismissEvent("flash_1")
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)
            assertEquals(1, manager.uiState.value.activeEvents.size)
            assertEquals(IslandPresentation.EXPANDED, manager.uiState.value.presentation)

            // Even after 60s, same timestampMs stays dismissed
            currentTime = 61_000L
            flashlight.emit(
                listOf(
                    IslandEvent(
                        id = "flash_1",
                        featureId = FeatureId.FLASHLIGHT,
                        priority = IslandPriority.HIGH,
                        timestampMs = 2_000L,
                        isOngoing = true,
                        payload = TestPayload("Flash unchanged"),
                    ),
                ),
            )
            runCurrent()
            assertEquals(1, manager.uiState.value.activeEvents.size)
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)

            // New trigger timestamp restores the dismissed feature
            flashlight.emit(
                listOf(
                    IslandEvent(
                        id = "flash_1",
                        featureId = FeatureId.FLASHLIGHT,
                        priority = IslandPriority.HIGH,
                        timestampMs = 62_000L,
                        isOngoing = true,
                        payload = TestPayload("Flash restarted"),
                    ),
                ),
            )
            runCurrent()
            assertEquals(2, manager.uiState.value.activeEvents.size)

            manager.stop()
        }

    @Test
    fun `ambient weather event remains visible even when showWhenIdle is false and no other app is active`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    showWhenIdle = false,
                    enabledFeatures = setOf(FeatureId.WEATHER, FeatureId.MEDIA),
                ),
            )
            val weather = FakeFeatureModule(FeatureId.WEATHER)
            val media = FakeFeatureModule(FeatureId.MEDIA)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(weather, media),
                nowMs = { 1_000L },
            )
            manager.start()

            weather.emit(
                listOf(
                    IslandEvent(
                        id = "weather_live",
                        featureId = FeatureId.WEATHER,
                        priority = IslandPriority.AMBIENT,
                        timestampMs = 1_000L,
                        isOngoing = true,
                        payload = TestPayload("22°"),
                    ),
                ),
            )
            runCurrent()

            assertTrue(manager.uiState.value.hasActiveEvent)
            assertEquals("weather_live", manager.uiState.value.primaryEvent?.id)

            // When media starts, media takes primary focus, weather stays available in activeEvents
            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 2_000L,
                        isOngoing = true,
                        payload = TestPayload("Playing"),
                    ),
                ),
            )
            runCurrent()
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)
            assertEquals(2, manager.uiState.value.activeEvents.size)

            // When media stops, weather immediately returns as the persistent pill
            media.emit(emptyList())
            runCurrent()
            assertEquals("weather_live", manager.uiState.value.primaryEvent?.id)

            manager.stop()
        }

    @Test
    fun `showIsland restores hidden island and dismissed weather immediately`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    enabledFeatures = setOf(FeatureId.WEATHER, FeatureId.MEDIA),
                ),
            )
            val weather = FakeFeatureModule(FeatureId.WEATHER)
            val media = FakeFeatureModule(FeatureId.MEDIA)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(weather, media),
                nowMs = { 1_000L },
            )
            manager.start()

            weather.emit(
                listOf(
                    IslandEvent(
                        id = "weather_live",
                        featureId = FeatureId.WEATHER,
                        priority = IslandPriority.AMBIENT,
                        timestampMs = 1_000L,
                        isOngoing = true,
                        payload = TestPayload("22°"),
                    ),
                ),
            )
            runCurrent()
            assertEquals("weather_live", manager.uiState.value.primaryEvent?.id)

            // User hides the island with swipe-up gesture
            manager.hideTemporarily()
            runCurrent()
            assertTrue(manager.uiState.value.isHiddenByUser)
            assertEquals(null, manager.uiState.value.primaryEvent)

            // Screen turns back on / unlocks -> showIsland restores weather immediately
            manager.showIsland()
            runCurrent()
            assertTrue(!manager.uiState.value.isHiddenByUser)
            assertEquals("weather_live", manager.uiState.value.primaryEvent?.id)

            manager.stop()
        }

    @Test
    fun `new app event un-hides island and restores previously dismissed weather`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    enabledFeatures = setOf(FeatureId.WEATHER, FeatureId.MEDIA),
                ),
            )
            val weather = FakeFeatureModule(FeatureId.WEATHER)
            val media = FakeFeatureModule(FeatureId.MEDIA)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(weather, media),
                nowMs = { 1_000L },
            )
            manager.start()

            weather.emit(
                listOf(
                    IslandEvent(
                        id = "weather_live",
                        featureId = FeatureId.WEATHER,
                        priority = IslandPriority.AMBIENT,
                        timestampMs = 1_000L,
                        isOngoing = true,
                        payload = TestPayload("22°"),
                    ),
                ),
            )
            runCurrent()

            // User dismisses weather pill, then swipes up to hide the island
            manager.dismissEvent("weather_live")
            manager.hideTemporarily()
            runCurrent()
            assertTrue(manager.uiState.value.isHiddenByUser)
            assertEquals(0, manager.uiState.value.activeEvents.size)

            // Opening a media app triggers the island again -> both media AND weather reappear
            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 2_000L,
                        isOngoing = true,
                        payload = TestPayload("Track"),
                    ),
                ),
            )
            runCurrent()

            assertTrue(!manager.uiState.value.isHiddenByUser)
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)
            assertEquals(2, manager.uiState.value.activeEvents.size)
            assertTrue(manager.uiState.value.activeEvents.any { it.id == "weather_live" })

            manager.stop()
        }

    @Test
    fun `horizontal switching stops at left and right limits without looping`() =
        runTest(UnconfinedTestDispatcher()) {
            val settings = MutableStateFlow(
                IslandSettings(
                    isIslandEnabled = true,
                    enabledFeatures = setOf(FeatureId.MEDIA, FeatureId.BATTERY),
                ),
            )
            val media = FakeFeatureModule(FeatureId.MEDIA)
            val battery = FakeFeatureModule(FeatureId.BATTERY)

            val manager = IslandEventManager(
                scope = backgroundScope,
                settingsFlow = settings,
                modules = listOf(media, battery),
                nowMs = { 1_000L },
            )
            manager.start()

            battery.emit(
                listOf(
                    IslandEvent(
                        id = "battery_1",
                        featureId = FeatureId.BATTERY,
                        priority = IslandPriority.LOW,
                        timestampMs = 1_500L,
                        isOngoing = true,
                        payload = TestPayload("80%"),
                    ),
                ),
            )
            media.emit(
                listOf(
                    IslandEvent(
                        id = "media_1",
                        featureId = FeatureId.MEDIA,
                        priority = IslandPriority.MEDIUM,
                        timestampMs = 2_000L,
                        isOngoing = true,
                        payload = TestPayload("Track"),
                    ),
                ),
            )
            runCurrent()

            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)
            // At leftmost limit (index 0): previous does nothing
            manager.selectPreviousEvent()
            runCurrent()
            assertEquals("media_1", manager.uiState.value.primaryEvent?.id)

            // Move right to last item
            manager.selectNextEvent()
            runCurrent()
            assertEquals("battery_1", manager.uiState.value.primaryEvent?.id)

            // At rightmost limit (lastIndex): next does nothing (no wrap-around)
            manager.selectNextEvent()
            runCurrent()
            assertEquals("battery_1", manager.uiState.value.primaryEvent?.id)

            manager.stop()
        }

    @Test
    fun `weather stays centered among other active islands for odd and even counts`() {
        fun event(id: String, featureId: FeatureId, weight: IslandPriority, ts: Long) = IslandEvent(
            id = id,
            featureId = featureId,
            priority = weight,
            timestampMs = ts,
            isOngoing = true,
            payload = TestPayload(id),
        )

        val w = event("weather_live", FeatureId.WEATHER, IslandPriority.AMBIENT, 1_000L)
        val a = event("media_1", FeatureId.MEDIA, IslandPriority.MEDIUM, 4_000L)
        val b = event("timer_1", FeatureId.TIMER, IslandPriority.HIGH, 3_000L)
        val c = event("battery_1", FeatureId.BATTERY, IslandPriority.LOW, 2_000L)
        val d = event("flash_1", FeatureId.FLASHLIGHT, IslandPriority.MEDIUM, 5_000L)

        // 3 total (odd): weather strictly in center (index 1)
        assertEquals(
            listOf("media_1", "weather_live", "battery_1"),
            orderEventsWithWeatherCentered(listOf(a, c, w)).map { it.id },
        )

        // 4 total (even): weather in one of the inner middle slots (not an edge!)
        val four = orderEventsWithWeatherCentered(listOf(b, a, c, w)).map { it.id }
        val idx4 = four.indexOf("weather_live")
        assertTrue(idx4 in 1..2)

        // 5 total (odd): weather strictly in center (index 2)
        assertEquals(
            listOf("flash_1", "timer_1", "weather_live", "media_1", "battery_1"),
            orderEventsWithWeatherCentered(listOf(d, b, a, c, w)).map { it.id },
        )
    }
}
