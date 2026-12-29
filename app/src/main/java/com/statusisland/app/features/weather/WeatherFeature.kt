package com.statusisland.app.features.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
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
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.FilterDrama
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import com.statusisland.app.R
import com.statusisland.app.core.model.DynamicColorMode
import com.statusisland.app.core.model.FeatureId
import com.statusisland.app.core.model.IslandSettings
import com.statusisland.app.core.prefs.SettingsRepository
import com.statusisland.app.core.ui.theme.LocalIslandColors
import com.statusisland.app.island.IslandEvent
import com.statusisland.app.island.IslandFeatureModule
import com.statusisland.app.island.IslandFeatureRenderer
import com.statusisland.app.island.IslandPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private class WeatherFeatureError(@param:StringRes val messageRes: Int) : IllegalStateException()

private fun Throwable.messageResOr(defaultRes: Int): Int =
    (this as? WeatherFeatureError)?.messageRes ?: defaultRes

private object WeatherApiClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    fun searchCities(
        query: String,
        languageTag: String,
        count: Int = 6,
    ): Result<List<GeocodedLocation>> = runCatching {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@runCatching emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val endpoint =
            "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=$count&language=$languageTag&format=json"
        val body = httpGet(endpoint)
        parseOpenMeteoGeocodingListJson(body)
    }

    fun geocodeCity(query: String, languageTag: String): Result<GeocodedLocation> = runCatching {
        searchCities(query, languageTag, count = 1).getOrThrow().firstOrNull()
            ?: throw WeatherFeatureError(R.string.weather_city_not_found)
    }

    fun fetchForecast(
        latitude: Double,
        longitude: Double,
        locationName: String,
    ): Result<WeatherPayload> = runCatching {
        val latStr = String.format(Locale.US, "%.4f", latitude)
        val lonStr = String.format(Locale.US, "%.4f", longitude)
        val endpoint = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$latStr&longitude=$lonStr" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=1"
        val body = httpGet(endpoint)
        parseOpenMeteoForecastJson(
            json = body,
            locationName = locationName,
            latitude = latitude,
            longitude = longitude,
            nowMs = System.currentTimeMillis(),
        ) ?: throw WeatherFeatureError(R.string.weather_invalid_response)
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "StatusIsland-Android/1.0")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                throw WeatherFeatureError(R.string.weather_server_error)
            }
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

class WeatherFeatureModule(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsState: StateFlow<IslandSettings>,
    private val settingsRepository: SettingsRepository,
    private val appLanguageTag: StateFlow<String>,
) : IslandFeatureModule {

    override val featureId: FeatureId = FeatureId.WEATHER

    private val _events = MutableStateFlow<List<IslandEvent>>(emptyList())
    override val events: StateFlow<List<IslandEvent>> = _events.asStateFlow()

    private val _weatherState = MutableStateFlow<WeatherPayload?>(null)
    val weatherState: StateFlow<WeatherPayload?> = _weatherState.asStateFlow()

    private val _statusMessage = MutableStateFlow<Int?>(null)
    val statusMessage: StateFlow<Int?> = _statusMessage.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _citySuggestions = MutableStateFlow<List<GeocodedLocation>>(emptyList())
    val citySuggestions: StateFlow<List<GeocodedLocation>> = _citySuggestions.asStateFlow()

    private val _isSearchingCities = MutableStateFlow(false)
    val isSearchingCities: StateFlow<Boolean> = _isSearchingCities.asStateFlow()

    private var isStarted = false
    private var periodicJob: Job? = null
    private var configWatchJob: Job? = null
    private var fetchJob: Job? = null
    private var suggestJob: Job? = null
    private var sessionTimestampMs: Long = 0L
    private var lastPinnedCityNormalized: String = ""
    private var lastObservedLanguageTag: String? = null

    override fun start() {
        if (isStarted) return
        isStarted = true
        // Always bump timestamp on (re)start so re-enabling Weather shows it even if dismissed before.
        sessionTimestampMs = System.currentTimeMillis()

        // Try immediate cache restore if settingsState already loaded from DataStore
        restoreFromCacheIfNeeded(settingsState.value)

        // If Weather is enabled and nothing cached yet, still publish an honest setup/loading pill
        // so enabling Weather ALWAYS displays the island (no fake temperatures!).
        if (_weatherState.value == null) {
            publishEvent(setupPlaceholder(settingsState.value))
        }

        configWatchJob = scope.launch {
            combine(settingsState, appLanguageTag) { settings, languageTag ->
                    WeatherConfigSnapshot(
                        useGps = settings.weatherUseGps,
                        city = settings.weatherCityQuery.trim(),
                        useFahrenheit = settings.weatherUseFahrenheit,
                        cachedJson = settings.weatherCachedJson,
                        languageTag = languageTag,
                    )
                }
                .distinctUntilChanged()
                .collect { cfg ->
                    val languageChanged = lastObservedLanguageTag != null &&
                        lastObservedLanguageTag != cfg.languageTag
                    lastObservedLanguageTag = cfg.languageTag
                    // Handle cold boot where DataStore emits real cachedJson AFTER start()
                    if (_weatherState.value == null && !cfg.cachedJson.isNullOrBlank()) {
                        WeatherPayload.fromCacheJson(cfg.cachedJson)?.let { restored ->
                            _weatherState.value = restored
                            publishEvent(restored)
                        }
                    }

                    val current = _weatherState.value
                    if (current != null) {
                        publishEvent(current)
                    } else {
                        publishEvent(setupPlaceholder(settingsState.value))
                    }

                    if (cfg.useGps || cfg.city.isNotBlank()) {
                        if (languageChanged) {
                            refreshNow(force = true)
                            return@collect
                        }
                        val normalizedCity = cfg.city.lowercase(Locale.ROOT)
                        val isAlreadyPinnedFetch = !cfg.useGps &&
                            normalizedCity.isNotBlank() &&
                            normalizedCity == lastPinnedCityNormalized &&
                            (_isRefreshing.value || (current != null && !current.needsSetup))
                        val stale = current == null ||
                            current.needsSetup ||
                            (System.currentTimeMillis() - current.fetchedAtMs) > STALE_THRESHOLD_MS ||
                            (!cfg.useGps && !isAlreadyPinnedFetch && !current.locationName.contains(cfg.city, ignoreCase = true))
                        if (stale && !isAlreadyPinnedFetch) {
                            refreshNow(force = false)
                        }
                    } else {
                        _statusMessage.value = R.string.weather_setup_city_or_gps
                    }
                }
        }

        periodicJob = scope.launch {
            while (isActive) {
                delay(REFRESH_INTERVAL_MS)
                refreshNow(force = true)
            }
        }
    }

    private fun restoreFromCacheIfNeeded(settings: IslandSettings) {
        if (_weatherState.value != null) return
        val cached = settings.weatherCachedJson
            ?.takeIf { it.isNotBlank() }
            ?.let { WeatherPayload.fromCacheJson(it) }
        if (cached != null) {
            _weatherState.value = cached
            publishEvent(cached)
        }
    }

    private fun setupPlaceholder(settings: IslandSettings): WeatherPayload = WeatherPayload(
        temperatureC = 0.0,
        apparentTempC = 0.0,
        tempMaxC = null,
        tempMinC = null,
        humidityPercent = 0,
        windKmh = 0.0,
        weatherCode = 2,
        isDay = true,
        condition = WeatherCondition.PARTLY_CLOUDY_DAY,
        locationName = "",
        latitude = 0.0,
        longitude = 0.0,
        fetchedAtMs = 0L,
        isRefreshing = settings.weatherUseGps || settings.weatherCityQuery.isNotBlank(),
        errorMessageRes = if (!settings.weatherUseGps && settings.weatherCityQuery.isBlank()) {
            R.string.weather_setup_city_or_gps
        } else {
            null
        },
        needsSetup = true,
    )

    private data class WeatherConfigSnapshot(
        val useGps: Boolean,
        val city: String,
        val useFahrenheit: Boolean,
        val cachedJson: String?,
        val languageTag: String,
    )

    override fun stop() {
        if (!isStarted) return
        isStarted = false
        periodicJob?.cancel()
        periodicJob = null
        configWatchJob?.cancel()
        configWatchJob = null
        fetchJob?.cancel()
        fetchJob = null
        suggestJob?.cancel()
        suggestJob = null
        _isRefreshing.value = false
        _isSearchingCities.value = false
        _citySuggestions.value = emptyList()
        _events.value = emptyList()
    }

    fun updateCityAutocompleteQuery(query: String) {
        suggestJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _isSearchingCities.value = false
            _citySuggestions.value = emptyList()
            return
        }
        suggestJob = scope.launch {
            _isSearchingCities.value = true
            delay(300L)
            val result = withContext(Dispatchers.IO) {
                WeatherApiClient.searchCities(trimmed, appLanguageTag.value, count = 6)
            }
            _isSearchingCities.value = false
            _citySuggestions.value = result.getOrDefault(emptyList())
        }
    }

    fun clearCitySuggestions() {
        suggestJob?.cancel()
        _isSearchingCities.value = false
        _citySuggestions.value = emptyList()
    }

    fun fetchForLocation(location: GeocodedLocation) {
        clearCitySuggestions()
        lastPinnedCityNormalized = location.name.trim().lowercase(Locale.ROOT)
        fetchJob?.cancel()
        fetchJob = scope.launch {
            _isRefreshing.value = true
            val currentPayload = _weatherState.value
            if (currentPayload != null) {
                val updating = currentPayload.copy(
                    isRefreshing = true,
                    errorMessage = null,
                    errorMessageRes = null,
                )
                _weatherState.value = updating
                if (isStarted) publishEvent(updating)
            } else if (isStarted) {
                publishEvent(setupPlaceholder(settingsState.value).copy(isRefreshing = true, locationName = location.name))
            }
            val forecastResult = withContext(Dispatchers.IO) {
                WeatherApiClient.fetchForecast(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    locationName = location.displayLabel,
                )
            }
            _isRefreshing.value = false
            forecastResult.onSuccess { payload ->
                _statusMessage.value = null
                _weatherState.value = payload
                sessionTimestampMs = System.currentTimeMillis()
                if (isStarted) {
                    publishEvent(payload)
                }
                runCatching {
                    settingsRepository.setWeatherCacheJson(payload.toCacheJson())
                }
            }.onFailure { err ->
                val messageRes = err.messageResOr(R.string.weather_no_connection)
                _statusMessage.value = messageRes
                val existing = _weatherState.value
                if (existing != null) {
                    val settled = existing.copy(
                        isRefreshing = false,
                        errorMessage = null,
                        errorMessageRes = messageRes,
                    )
                    _weatherState.value = settled
                    if (isStarted) publishEvent(settled)
                } else if (isStarted) {
                    publishEvent(
                        setupPlaceholder(settingsState.value).copy(
                            isRefreshing = false,
                            errorMessage = null,
                            errorMessageRes = messageRes,
                        ),
                    )
                }
            }
        }
    }

    fun refreshNow(force: Boolean = true) {
        if (!isStarted && !force) return
        if (_isRefreshing.value && !force) return
        fetchJob?.cancel()
        fetchJob = scope.launch {
            val cfg = settingsState.value
            _isRefreshing.value = true
            _weatherState.value?.let { current ->
                val updating = current.copy(
                    isRefreshing = true,
                    errorMessage = null,
                    errorMessageRes = null,
                )
                _weatherState.value = updating
                publishEvent(updating)
            }

            val resolvedLocation: Result<GeocodedLocation> = withContext(Dispatchers.IO) {
                if (cfg.weatherUseGps) {
                    resolveDeviceLocation()
                } else {
                    val query = cfg.weatherCityQuery.trim()
                    if (query.isEmpty()) {
                        Result.failure(
                            WeatherFeatureError(R.string.weather_setup_city_or_gps),
                        )
                    } else {
                        WeatherApiClient.geocodeCity(query, appLanguageTag.value)
                    }
                }
            }

            val location = resolvedLocation.getOrElse { err ->
                val messageRes = err.messageResOr(R.string.weather_location_error)
                _statusMessage.value = messageRes
                _isRefreshing.value = false
                _weatherState.value?.let { existing ->
                    val settled = existing.copy(
                        isRefreshing = false,
                        errorMessage = null,
                        errorMessageRes = messageRes,
                    )
                    _weatherState.value = settled
                    if (isStarted) publishEvent(settled)
                }
                return@launch
            }

            val forecastResult = withContext(Dispatchers.IO) {
                WeatherApiClient.fetchForecast(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    locationName = location.displayLabel,
                )
            }

            _isRefreshing.value = false
            forecastResult.onSuccess { payload ->
                _statusMessage.value = null
                _weatherState.value = payload
                if (force || sessionTimestampMs == 0L) {
                    sessionTimestampMs = System.currentTimeMillis()
                }
                if (isStarted) {
                    publishEvent(payload)
                }
                runCatching {
                    settingsRepository.setWeatherCacheJson(payload.toCacheJson())
                }
            }.onFailure { err ->
                val messageRes = err.messageResOr(R.string.weather_no_connection)
                _statusMessage.value = messageRes
                val existing = _weatherState.value
                if (existing != null) {
                    val settled = existing.copy(
                        isRefreshing = false,
                        errorMessage = null,
                        errorMessageRes = messageRes,
                    )
                    _weatherState.value = settled
                    if (isStarted) publishEvent(settled)
                } else if (isStarted) {
                    publishEvent(
                        setupPlaceholder(settingsState.value).copy(
                            isRefreshing = false,
                            errorMessage = null,
                            errorMessageRes = messageRes,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun resolveDeviceLocation(): Result<GeocodedLocation> {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) {
            return Result.failure(
                WeatherFeatureError(R.string.weather_location_permission),
            )
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return Result.failure(WeatherFeatureError(R.string.weather_location_service_unavailable))

        val lastKnown = readBestLastKnownLocation(lm)
        val location = lastKnown ?: requestSingleCoarseFix(lm)
            ?: return Result.failure(
                WeatherFeatureError(R.string.weather_location_unavailable),
            )

        val placeLabel = reverseGeocodeName(location.latitude, location.longitude)
        return Result.success(
            GeocodedLocation(
                name = placeLabel,
                region = "",
                latitude = location.latitude,
                longitude = location.longitude,
            ),
        )
    }

    @SuppressLint("MissingPermission")
    private fun readBestLastKnownLocation(lm: LocationManager): Location? {
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.GPS_PROVIDER,
        )
        return providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleCoarseFix(lm: LocationManager): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return null
        }
        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    lm.getCurrentLocation(
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(context),
                    ) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private suspend fun reverseGeocodeName(lat: Double, lon: Double): String {
        val coordsFallback = String.format(Locale.US, "%.2f, %.2f", lat, lon)
        if (!Geocoder.isPresent()) return coordsFallback
        val geocoder = Geocoder(context, Locale.forLanguageTag(appLanguageTag.value))
        val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(5_000L) {
                suspendCancellableCoroutine<android.location.Address?> { cont ->
                    runCatching {
                        geocoder.getFromLocation(
                            lat,
                            lon,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                    if (cont.isActive) cont.resume(addresses.firstOrNull())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(null)
                                }
                            },
                        )
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            }.getOrNull()
        }
        return addr?.locality
            ?: addr?.subAdminArea
            ?: addr?.adminArea
            ?: coordsFallback
    }

    private fun publishEvent(payload: WeatherPayload) {
        if (!isStarted) return
        val timestamp = if (sessionTimestampMs == 0L) {
            System.currentTimeMillis().also { sessionTimestampMs = it }
        } else {
            sessionTimestampMs
        }
        _events.value = listOf(
            IslandEvent(
                id = WEATHER_EVENT_ID,
                featureId = FeatureId.WEATHER,
                priority = IslandPriority.AMBIENT,
                timestampMs = timestamp,
                isOngoing = true,
                isTransientAlert = false,
                payload = payload,
            ),
        )
    }

    companion object {
        const val WEATHER_EVENT_ID = "weather_live"
        private const val REFRESH_INTERVAL_MS = 30L * 60L * 1000L
        private const val STALE_THRESHOLD_MS = 10L * 60L * 1000L
    }
}

fun weatherIconFor(condition: WeatherCondition): ImageVector = when (condition) {
    WeatherCondition.CLEAR_DAY -> Icons.Rounded.WbSunny
    WeatherCondition.CLEAR_NIGHT -> Icons.Rounded.NightsStay
    WeatherCondition.PARTLY_CLOUDY_DAY -> Icons.Rounded.FilterDrama
    WeatherCondition.PARTLY_CLOUDY_NIGHT -> Icons.Rounded.WbCloudy
    WeatherCondition.CLOUDY -> Icons.Rounded.Cloud
    WeatherCondition.FOG -> Icons.Rounded.Grain
    WeatherCondition.DRIZZLE -> Icons.Rounded.Grain
    WeatherCondition.RAIN -> Icons.Rounded.WaterDrop
    WeatherCondition.SNOW -> Icons.Rounded.AcUnit
    WeatherCondition.THUNDERSTORM -> Icons.Rounded.Thunderstorm
}

class WeatherFeatureRenderer(
    private val module: WeatherFeatureModule,
) : IslandFeatureRenderer {

    override val featureId: FeatureId = FeatureId.WEATHER

    @Composable
    override fun CompactLeading(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? WeatherPayload ?: return
        val colors = LocalIslandColors.current
        val iconTint = if (settings.dynamicColorMode == DynamicColorMode.PER_APP) {
            Color(payload.condition.accentArgb)
        } else {
            colors.accentOnSurface
        }
        Icon(
            imageVector = weatherIconFor(payload.condition),
            contentDescription = stringResource(payload.condition.labelRes),
            tint = iconTint,
            modifier = Modifier.size(settings.iconSizeDp.dp),
        )
    }

    @Composable
    override fun CompactTrailing(event: IslandEvent, settings: IslandSettings) {
        val payload = event.payload as? WeatherPayload ?: return
        val colors = LocalIslandColors.current
        Text(
            text = payload.formatTemp(settings.weatherUseFahrenheit),
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }

    @Composable
    override fun ExpandedContent(
        event: IslandEvent,
        settings: IslandSettings,
        onInteract: () -> Unit,
        onCollapse: () -> Unit,
    ) {
        val payload = event.payload as? WeatherPayload ?: return
        val colors = LocalIslandColors.current
        if (payload.needsSetup) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onInteract()
                        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
                            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (launch != null) runCatching { ctx.startActivity(launch) }
                        onCollapse()
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.accentOnSurface.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = colors.accentOnSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (payload.isRefreshing) R.string.weather_searching
                            else R.string.weather_setup_title,
                        ),
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(
                            payload.errorMessageRes ?: R.string.weather_setup_message,
                        ),
                        color = colors.onSurfaceMuted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.chipBackground)
                        .clickable {
                            onInteract()
                            module.refreshNow(force = true)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.weather_retry),
                        tint = colors.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            return
        }
        val useF = settings.weatherUseFahrenheit
        val weatherAccent = if (settings.dynamicColorMode == DynamicColorMode.PER_APP) {
            Color(payload.condition.accentArgb)
        } else {
            colors.accentOnSurface
        }
        val spinAngle = if (payload.isRefreshing) {
            val infinite = rememberInfiniteTransition(label = "weatherRefresh")
            val angle by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "weatherSpin",
            )
            angle
        } else {
            0f
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(weatherAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = weatherIconFor(payload.condition),
                        contentDescription = stringResource(payload.condition.labelRes),
                        tint = weatherAccent,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = payload.locationName.ifBlank { stringResource(R.string.weather_location) },
                            color = colors.onSurfaceMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(weatherConditionDescriptionRes(payload.weatherCode, payload.isDay)),
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (payload.tempMaxC != null && payload.tempMinC != null) {
                        Text(
                            text = stringResource(
                                R.string.weather_temperature_range,
                                payload.formatTemp(useF, payload.tempMaxC),
                                payload.formatTemp(useF, payload.tempMinC),
                            ),
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = colors.onSurfaceMuted,
                            fontSize = 11.sp,
                        )
                    }
                }

                Text(
                    text = payload.formatTemp(useF),
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-1.2).sp,
                    ),
                    color = colors.onSurface,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeatherMetricPill(
                    icon = Icons.Rounded.DeviceThermostat,
                    label = stringResource(
                        R.string.weather_feels_like,
                        payload.formatTemp(useF, payload.apparentTempC),
                    ),
                    modifier = Modifier.weight(1f),
                )
                WeatherMetricPill(
                    icon = Icons.Rounded.WaterDrop,
                    label = "${payload.humidityPercent}%",
                    modifier = Modifier.weight(0.8f),
                )
                WeatherMetricPill(
                    icon = Icons.Rounded.Air,
                    label = payload.formatWind(useF),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
                val timeFormat = remember(locale) { SimpleDateFormat("HH:mm", locale) }
                val timeLabel = if (payload.fetchedAtMs > 0L) {
                    stringResource(R.string.weather_updated, timeFormat.format(Date(payload.fetchedAtMs)))
                } else {
                    stringResource(R.string.weather_live)
                }
                Text(
                    text = payload.errorMessageRes?.let { stringResource(it) } ?: timeLabel,
                    color = if (payload.errorMessageRes != null) Color(0xFFF59E0B) else colors.onSurfaceSubtle,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.chipBackground)
                        .clickable {
                            onInteract()
                            module.refreshNow(force = true)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.weather_refresh),
                        tint = colors.onSurface,
                        modifier = Modifier
                            .size(15.dp)
                            .graphicsLayer { rotationZ = spinAngle },
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherMetricPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIslandColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.chipBackground)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceMuted,
            modifier = Modifier.size(13.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
