package com.statusisland.app.events

import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandPresentation
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IslandUiState(
    val primaryEvent: IslandEvent? = null,
    val activeEvents: List<IslandEvent> = emptyList(),
    val queuedCount: Int = 0,
    val presentation: IslandPresentation = IslandPresentation.COLLAPSED,
    val isUserInteracting: Boolean = false,
    val isHiddenByUser: Boolean = false,
) {
    val hasActiveEvent: Boolean get() = primaryEvent != null
    val activeIndex: Int
        get() {
            val current = primaryEvent ?: return -1
            return activeEvents.indexOfFirst { it.id == current.id }
        }
}

/**
 * Smart orchestrator that arbitrates simultaneous events, enforces priorities,
 * prevents disruptive notification hijacking during user interaction, and manages
 * queues, auto-collapse timers, and event switching.
 */
class IslandEventManager(
    private val scope: CoroutineScope,
    private val settingsFlow: Flow<IslandSettings>,
    private val modules: List<IslandFeatureModule>,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    private val queuedEvents = LinkedHashMap<String, IslandEvent>()
    private val dismissedSignatures = HashMap<String, Long>()
    private val seenTransientIds = HashSet<String>()
    private val seenEventIds = HashSet<String>()
    private val suppressedEventSignatures = HashMap<String, Long>()

    private var userPinnedEventId: String? = null
    private var lastSettings: IslandSettings = IslandSettings()
    private var lastRawEvents: List<IslandEvent> = emptyList()
    private var startedModules: Set<FeatureId> = emptySet()

    private var autoCollapseJob: Job? = null
    private var expiryJob: Job? = null
    private var interactionCooldownJob: Job? = null
    private var collectJob: Job? = null

    fun start() {
        if (collectJob != null) return

        collectJob = scope.launch {
            val moduleFlows = modules.map { it.events }
            val combinedModulesFlow = if (moduleFlows.isEmpty()) {
                MutableStateFlow(emptyList<IslandEvent>())
            } else {
                combine(moduleFlows) { lists -> lists.flatMap { it } }
            }

            combine(settingsFlow, combinedModulesFlow) { settings, rawEvents ->
                settings to rawEvents
            }.collect { (settings, rawEvents) ->
                syncRunningModules(settings)
                lastSettings = settings
                lastRawEvents = rawEvents
                reconcileEvents(settings, rawEvents)
            }
        }
    }

    fun stop() {
        collectJob?.cancel()
        collectJob = null
        autoCollapseJob?.cancel()
        expiryJob?.cancel()
        interactionCooldownJob?.cancel()
        modules.forEach { it.stop() }
        startedModules = emptySet()
    }

    fun expand() {
        if (_uiState.value.primaryEvent == null) return
        _uiState.update { it.copy(presentation = IslandPresentation.EXPANDED) }
        notifyInteraction()
    }

    fun openStack() {
        _uiState.update { it.copy(presentation = IslandPresentation.STACKED) }
        notifyInteraction()
    }

    fun toggleStacked() {
        if (_uiState.value.presentation == IslandPresentation.STACKED) {
            collapse()
        } else {
            openStack()
        }
    }

    fun collapse() {
        autoCollapseJob?.cancel()
        interactionCooldownJob?.cancel()
        _uiState.update {
            it.copy(
                presentation = IslandPresentation.COLLAPSED,
                isUserInteracting = false,
            )
        }
        promoteNextQueuedIfReady()
    }

    fun toggleExpanded() {
        if (_uiState.value.presentation != IslandPresentation.COLLAPSED) {
            collapse()
        } else {
            expand()
        }
    }

    fun notifyInteraction() {
        _uiState.update { it.copy(isUserInteracting = true) }
        interactionCooldownJob?.cancel()
        interactionCooldownJob = scope.launch {
            delay(2500L)
            _uiState.update { it.copy(isUserInteracting = false) }
            promoteNextQueuedIfReady()
        }
        scheduleAutoCollapse()
    }

    fun selectNextEvent() {
        val list = _uiState.value.activeEvents
        if (list.size <= 1) return
        val currentIdx = _uiState.value.activeIndex.coerceAtLeast(0)
        if (currentIdx >= list.lastIndex) return
        selectEvent(list[currentIdx + 1].id)
    }

    fun selectPreviousEvent() {
        val list = _uiState.value.activeEvents
        if (list.size <= 1) return
        val currentIdx = _uiState.value.activeIndex.coerceAtLeast(0)
        if (currentIdx <= 0) return
        selectEvent(list[currentIdx - 1].id)
    }

    fun selectEventAndExpand(eventId: String) {
        val target = _uiState.value.activeEvents.firstOrNull { it.id == eventId } ?: return
        userPinnedEventId = target.id
        _uiState.update {
            it.copy(
                primaryEvent = target,
                presentation = IslandPresentation.EXPANDED,
            )
        }
        notifyInteraction()
    }

    fun selectEvent(eventId: String) {
        val target = _uiState.value.activeEvents.firstOrNull { it.id == eventId } ?: return
        userPinnedEventId = target.id
        _uiState.update { it.copy(primaryEvent = target) }
        notifyInteraction()
    }

    fun showIsland() {
        suppressedEventSignatures.clear()
        dismissedSignatures.clear()
        _uiState.update { it.copy(isHiddenByUser = false) }
        if (lastSettings.isIslandEnabled) {
            reconcileEvents(lastSettings, lastRawEvents)
        }
    }

    fun hideTemporarily() {
        autoCollapseJob?.cancel()
        interactionCooldownJob?.cancel()
        suppressedEventSignatures.clear()
        _uiState.value.activeEvents.forEach { event ->
            suppressedEventSignatures[event.id] = event.timestampMs
        }
        queuedEvents.clear()
        userPinnedEventId = null
        _uiState.update {
            it.copy(
                primaryEvent = null,
                activeEvents = emptyList(),
                queuedCount = 0,
                presentation = IslandPresentation.COLLAPSED,
                isUserInteracting = false,
                isHiddenByUser = true,
            )
        }
    }

    fun dismissEvent(eventId: String) {
        val target = _uiState.value.activeEvents.firstOrNull { it.id == eventId }
            ?: queuedEvents[eventId]
        dismissedSignatures[eventId] = target?.timestampMs ?: nowMs()
        queuedEvents.remove(eventId)
        if (userPinnedEventId == eventId) {
            userPinnedEventId = null
        }
        val currentState = _uiState.value
        val remaining = orderEventsWithWeatherCentered(
            currentState.activeEvents
                .filterNot { it.id == eventId }
                .sortedWith(
                    compareByDescending<IslandEvent> { it.priority.weight }
                        .thenByDescending { it.timestampMs },
                ),
        )
        val currentPrimary = currentState.primaryEvent
        val nextPrimary = if (currentPrimary != null && currentPrimary.id != eventId) {
            remaining.firstOrNull { it.id == currentPrimary.id } ?: remaining.firstOrNull()
        } else {
            remaining.firstOrNull()
        }
        val nextPresentation = if (nextPrimary == null) {
            IslandPresentation.COLLAPSED
        } else {
            currentState.presentation
        }
        _uiState.update {
            it.copy(
                activeEvents = remaining,
                primaryEvent = nextPrimary,
                presentation = nextPresentation,
                queuedCount = queuedEvents.size,
            )
        }
    }

    private fun syncRunningModules(settings: IslandSettings) {
        val desired = if (settings.isIslandEnabled) settings.enabledFeatures else emptySet()
        modules.forEach { module ->
            val shouldRun = module.featureId in desired
            val isRunning = module.featureId in startedModules
            if (shouldRun && !isRunning) {
                module.start()
                startedModules = startedModules + module.featureId
            } else if (!shouldRun && isRunning) {
                module.stop()
                startedModules = startedModules - module.featureId
            }
        }
    }

    private fun reconcileEvents(settings: IslandSettings, rawEvents: List<IslandEvent>) {
        val currentMs = nowMs()
        // Prune dismissed signatures when an event stops completely or emits a new trigger timestamp
        val rawById = rawEvents.associateBy { it.id }
        dismissedSignatures.entries.removeIf { (id, sig) ->
            val current = rawById[id]
            current == null || current.timestampMs != sig
        }

        // Whenever another app/activity triggers the island again, automatically restore Weather
        // if it was previously dismissed individually so it stays fixed beside active apps.
        val hasNewNonWeatherTrigger = rawEvents.any { event ->
            event.featureId != FeatureId.WEATHER &&
                event.featureId in settings.enabledFeatures &&
                (event.expiresAtMs == null || event.expiresAtMs > currentMs) &&
                suppressedEventSignatures[event.id] != event.timestampMs &&
                dismissedSignatures[event.id] != event.timestampMs &&
                if (event.isTransientAlert) {
                    event.id !in seenTransientIds
                } else {
                    event.id !in seenEventIds
                }
        }
        if (hasNewNonWeatherTrigger && FeatureId.WEATHER in settings.enabledFeatures) {
            rawEvents.forEach { ev ->
                if (ev.featureId == FeatureId.WEATHER) {
                    dismissedSignatures.remove(ev.id)
                }
            }
        }

        fun buildValidEvents(): List<IslandEvent> = rawEvents
            .asSequence()
            .filter { it.featureId in settings.enabledFeatures }
            .filter { dismissedSignatures[it.id] != it.timestampMs }
            .filter { it.expiresAtMs == null || it.expiresAtMs > currentMs }
            .sortedWith(
                compareByDescending<IslandEvent> { it.priority.weight }
                    .thenByDescending { it.timestampMs },
            )
            .toList()

        var validEvents = buildValidEvents()

        if (_uiState.value.isHiddenByUser || suppressedEventSignatures.isNotEmpty()) {
            // Remove entries that stopped completely
            val currentById = validEvents.associateBy { it.id }
            suppressedEventSignatures.keys.retainAll(currentById.keys)

            // If any new event or updated trigger arrived, un-suppress the island AND restore Weather
            val hasNewTrigger = validEvents.any { event ->
                suppressedEventSignatures[event.id] != event.timestampMs
            }
            if (hasNewTrigger) {
                suppressedEventSignatures.clear()
                if (FeatureId.WEATHER in settings.enabledFeatures) {
                    rawEvents.forEach { ev ->
                        if (ev.featureId == FeatureId.WEATHER) {
                            dismissedSignatures.remove(ev.id)
                        }
                    }
                    validEvents = buildValidEvents()
                }
                _uiState.update { it.copy(isHiddenByUser = false) }
            } else {
                _uiState.update {
                    it.copy(
                        activeEvents = emptyList(),
                        primaryEvent = null,
                        queuedCount = 0,
                        presentation = IslandPresentation.COLLAPSED,
                        isUserInteracting = false,
                        isHiddenByUser = true,
                    )
                }
                return
            }
        }

        val currentState = _uiState.value
        val isOpen = currentState.presentation != IslandPresentation.COLLAPSED
        val isBusyExpanding = isOpen &&
            (currentState.isUserInteracting || settings.keepExpandedOnInteraction)
        val currentPrimary = currentState.primaryEvent

        val newlyArrivedNonTransient = validEvents
            .filter { !it.isTransientAlert && it.id !in seenEventIds }
            .maxByOrNull { it.timestampMs }
        validEvents.forEach { if (!it.isTransientAlert) seenEventIds.add(it.id) }
        seenEventIds.retainAll(validEvents.mapTo(HashSet()) { it.id })

        val acceptedEvents = ArrayList<IslandEvent>(validEvents.size)
        for (event in validEvents) {
            val isNewTransient = event.isTransientAlert && event.id !in seenTransientIds
            if (isNewTransient &&
                isBusyExpanding &&
                currentPrimary != null &&
                currentPrimary.id != event.id &&
                event.priority.weight < IslandPriority.CRITICAL.weight &&
                event.priority.weight <= currentPrimary.priority.weight
            ) {
                // Queue transient low/medium alerts instead of interrupting active user panel
                queuedEvents[event.id] = event
            } else {
                acceptedEvents.add(event)
                if (event.isTransientAlert) {
                    seenTransientIds.add(event.id)
                }
            }
        }

        // Clean queued events that expired or were disabled
        val validIds = validEvents.mapTo(HashSet()) { it.id }
        queuedEvents.keys.retainAll(validIds)

        val chosenPrimary = when {
            acceptedEvents.isEmpty() -> {
                userPinnedEventId = null
                null
            }
            // Critical event always preempts
            acceptedEvents.first().priority == IslandPriority.CRITICAL -> {
                userPinnedEventId = null
                acceptedEvents.first()
            }
            // Keep current panel stable while user is actively interacting in expanded mode
            isBusyExpanding && currentPrimary != null -> {
                acceptedEvents.firstOrNull { it.id == currentPrimary.id } ?: acceptedEvents.first()
            }
            // Newly triggered event (e.g. starting Timer while Charging) takes immediate focus
            newlyArrivedNonTransient != null &&
                acceptedEvents.any { it.id == newlyArrivedNonTransient.id } -> {
                userPinnedEventId = null
                acceptedEvents.first { it.id == newlyArrivedNonTransient.id }
            }
            userPinnedEventId != null -> {
                val pinned = acceptedEvents.firstOrNull { it.id == userPinnedEventId }
                if (pinned == null) {
                    userPinnedEventId = null
                    acceptedEvents.first()
                } else {
                    pinned
                }
            }
            else -> acceptedEvents.first()
        }

        val nextPresentation = if (
            chosenPrimary == null &&
            currentState.presentation != IslandPresentation.STACKED
        ) {
            IslandPresentation.COLLAPSED
        } else {
            currentState.presentation
        }

        val orderedEvents = orderEventsWithWeatherCentered(acceptedEvents)
        _uiState.update {
            it.copy(
                activeEvents = orderedEvents,
                primaryEvent = chosenPrimary,
                presentation = nextPresentation,
                queuedCount = queuedEvents.size,
            )
        }

        scheduleExpiryCheck(validEvents)
        if (nextPresentation != IslandPresentation.COLLAPSED) {
            scheduleAutoCollapse()
        }
    }

    private fun promoteNextQueuedIfReady() {
        if (queuedEvents.isEmpty()) return
        val currentState = _uiState.value
        if (currentState.presentation != IslandPresentation.COLLAPSED && currentState.isUserInteracting) {
            return
        }
        val currentMs = nowMs()
        val iterator = queuedEvents.entries.iterator()
        while (iterator.hasNext()) {
            val (_, queued) = iterator.next()
            iterator.remove()
            if (queued.expiresAtMs == null || queued.expiresAtMs > currentMs) {
                seenTransientIds.add(queued.id)
                userPinnedEventId = null
                val updatedList = orderEventsWithWeatherCentered(
                    (listOf(queued) + currentState.activeEvents.filterNot { it.id == queued.id })
                        .sortedWith(
                            compareByDescending<IslandEvent> { it.priority.weight }
                                .thenByDescending { it.timestampMs },
                        ),
                )
                _uiState.update {
                    it.copy(
                        activeEvents = updatedList,
                        primaryEvent = queued,
                        queuedCount = queuedEvents.size,
                    )
                }
                scheduleExpiryCheck(updatedList)
                return
            }
        }
    }

    private fun scheduleAutoCollapse() {
        autoCollapseJob?.cancel()
        val settings = lastSettings
        if (!settings.autoCollapseEnabled) return
        if (_uiState.value.presentation == IslandPresentation.COLLAPSED) return

        autoCollapseJob = scope.launch {
            delay(settings.autoCollapseDelayMs)
            collapse()
        }
    }

    private fun scheduleExpiryCheck(events: List<IslandEvent>) {
        expiryJob?.cancel()
        val currentMs = nowMs()
        val nextExpiry = events.mapNotNull { it.expiresAtMs }.minOrNull() ?: return
        val waitMs = (nextExpiry - currentMs).coerceAtLeast(100L)
        expiryJob = scope.launch {
            delay(waitMs)
            val filtered = orderEventsWithWeatherCentered(
                _uiState.value.activeEvents
                    .filter { it.expiresAtMs == null || it.expiresAtMs > nowMs() }
                    .sortedWith(
                        compareByDescending<IslandEvent> { it.priority.weight }
                            .thenByDescending { it.timestampMs },
                    ),
            )
            val nextPrimary = filtered.firstOrNull { it.id == userPinnedEventId } ?: filtered.firstOrNull()
            _uiState.update {
                it.copy(
                    activeEvents = filtered,
                    primaryEvent = nextPrimary,
                    presentation = if (nextPrimary == null) IslandPresentation.COLLAPSED else it.presentation,
                )
            }
            promoteNextQueuedIfReady()
            scheduleExpiryCheck(filtered)
        }
    }
}

/**
 * Places active events in priority/recency order while keeping WEATHER centered among the rest
 * so the always-on island sits between left and right neighbors instead of on an outer edge.
 * For even totals it occupies one of the two middle slots.
 */
internal fun orderEventsWithWeatherCentered(events: List<IslandEvent>): List<IslandEvent> {
    if (events.size <= 1) return events
    val weatherEvents = events.filter { it.featureId == FeatureId.WEATHER }
    if (weatherEvents.isEmpty()) return events
    val others = events.filterNot { it.featureId == FeatureId.WEATHER }
    val insertIndex = others.size / 2
    return buildList(events.size) {
        addAll(others.subList(0, insertIndex))
        addAll(weatherEvents)
        addAll(others.subList(insertIndex, others.size))
    }
}
