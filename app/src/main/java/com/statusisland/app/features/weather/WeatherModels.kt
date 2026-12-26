package com.statusisland.app.features.weather

import com.statusisland.app.island.IslandPayload
import org.json.JSONObject
import kotlin.math.roundToInt

enum class WeatherCondition(val labelEs: String, val accentArgb: Long) {
    CLEAR_DAY("Despejado", 0xFFFBBF24L),
    CLEAR_NIGHT("Noche despejada", 0xFF818CF8L),
    PARTLY_CLOUDY_DAY("Parcialmente nublado", 0xFFFCD34DL),
    PARTLY_CLOUDY_NIGHT("Nubes dispersas", 0xFF94A3B8L),
    CLOUDY("Nublado", 0xFF94A3B8L),
    FOG("Niebla", 0xFFCBD5E1L),
    DRIZZLE("Llovizna", 0xFF38BDF8L),
    RAIN("Lluvia", 0xFF0EA5E9L),
    SNOW("Nieve", 0xFFBAE6FDL),
    THUNDERSTORM("Tormenta", 0xFFA78BFAL),
}

data class WeatherPayload(
    val temperatureC: Double,
    val apparentTempC: Double,
    val tempMaxC: Double?,
    val tempMinC: Double?,
    val humidityPercent: Int,
    val windKmh: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val condition: WeatherCondition,
    val locationName: String,
    val latitude: Double,
    val longitude: Double,
    val fetchedAtMs: Long,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val needsSetup: Boolean = false,
) : IslandPayload {
    fun formatTemp(useFahrenheit: Boolean, tempC: Double = temperatureC): String {
        if (needsSetup) return "--°"
        val value = if (useFahrenheit) tempC * 9.0 / 5.0 + 32.0 else tempC
        return "${value.roundToInt()}°"
    }

    fun formatTempWithUnit(useFahrenheit: Boolean, tempC: Double = temperatureC): String {
        if (needsSetup) return "--°"
        val value = if (useFahrenheit) tempC * 9.0 / 5.0 + 32.0 else tempC
        val unit = if (useFahrenheit) "F" else "C"
        return "${value.roundToInt()}°$unit"
    }

    fun formatWind(useFahrenheit: Boolean): String = if (useFahrenheit) {
        "${(windKmh * 0.621371).roundToInt()} mph"
    } else {
        "${windKmh.roundToInt()} km/h"
    }

    fun toCacheJson(): String = JSONObject().apply {
        put("temperatureC", temperatureC)
        put("apparentTempC", apparentTempC)
        if (tempMaxC != null) put("tempMaxC", tempMaxC)
        if (tempMinC != null) put("tempMinC", tempMinC)
        put("humidityPercent", humidityPercent)
        put("windKmh", windKmh)
        put("weatherCode", weatherCode)
        put("isDay", isDay)
        put("locationName", locationName)
        put("latitude", latitude)
        put("longitude", longitude)
        put("fetchedAtMs", fetchedAtMs)
    }.toString()

    companion object {
        fun fromCacheJson(raw: String): WeatherPayload? = runCatching {
            val obj = JSONObject(raw)
            val code = obj.getInt("weatherCode")
            val isDay = obj.optBoolean("isDay", true)
            WeatherPayload(
                temperatureC = obj.getDouble("temperatureC"),
                apparentTempC = obj.optDouble("apparentTempC", obj.getDouble("temperatureC")),
                tempMaxC = if (obj.has("tempMaxC") && !obj.isNull("tempMaxC")) obj.getDouble("tempMaxC") else null,
                tempMinC = if (obj.has("tempMinC") && !obj.isNull("tempMinC")) obj.getDouble("tempMinC") else null,
                humidityPercent = obj.optInt("humidityPercent", 0),
                windKmh = obj.optDouble("windKmh", 0.0),
                weatherCode = code,
                isDay = isDay,
                condition = mapWmoCodeToCondition(code, isDay),
                locationName = obj.optString("locationName", "Ubicación"),
                latitude = obj.optDouble("latitude", 0.0),
                longitude = obj.optDouble("longitude", 0.0),
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
            )
        }.getOrNull()
    }
}

data class GeocodedLocation(
    val name: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
) {
    val displayLabel: String
        get() = if (region.isNotBlank() && !region.equals(name, ignoreCase = true)) {
            "$name, $region"
        } else {
            name
        }
}

/**
 * Maps WMO Weather Interpretation Codes returned by Open-Meteo to visual/semantic conditions.
 */
fun mapWmoCodeToCondition(code: Int, isDay: Boolean): WeatherCondition = when (code) {
    0 -> if (isDay) WeatherCondition.CLEAR_DAY else WeatherCondition.CLEAR_NIGHT
    1, 2 -> if (isDay) WeatherCondition.PARTLY_CLOUDY_DAY else WeatherCondition.PARTLY_CLOUDY_NIGHT
    3 -> WeatherCondition.CLOUDY
    45, 48 -> WeatherCondition.FOG
    51, 53, 55, 56, 57 -> WeatherCondition.DRIZZLE
    61, 63, 65, 66, 67, 80, 81, 82 -> WeatherCondition.RAIN
    71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
    95, 96, 99 -> WeatherCondition.THUNDERSTORM
    else -> if (isDay) WeatherCondition.PARTLY_CLOUDY_DAY else WeatherCondition.PARTLY_CLOUDY_NIGHT
}

fun weatherConditionDescription(code: Int, isDay: Boolean): String = when (code) {
    0 -> if (isDay) "Cielo despejado" else "Noche despejada"
    1 -> if (isDay) "Mayormente despejado" else "Mayormente despejado"
    2 -> "Parcialmente nublado"
    3 -> "Nublado"
    45 -> "Niebla"
    48 -> "Niebla helada"
    51 -> "Llovizna ligera"
    53 -> "Llovizna moderada"
    55 -> "Llovizna densa"
    56, 57 -> "Llovizna helada"
    61 -> "Lluvia ligera"
    63 -> "Lluvia moderada"
    65 -> "Lluvia fuerte"
    66, 67 -> "Lluvia helada"
    71 -> "Nieve ligera"
    73 -> "Nieve moderada"
    75 -> "Nieve intensa"
    77 -> "Granizo menudo"
    80 -> "Chubascos ligeros"
    81 -> "Chubascos moderados"
    82 -> "Chubascos intensos"
    85, 86 -> "Chubascos de nieve"
    95 -> "Tormenta eléctrica"
    96, 99 -> "Tormenta con granizo"
    else -> mapWmoCodeToCondition(code, isDay).labelEs
}

internal fun parseOpenMeteoForecastJson(
    json: String,
    locationName: String,
    latitude: Double,
    longitude: Double,
    nowMs: Long,
): WeatherPayload? = runCatching {
    val root = JSONObject(json)
    val current = root.getJSONObject("current")
    val tempC = current.getDouble("temperature_2m")
    val apparentC = current.optDouble("apparent_temperature", tempC)
    val humidity = current.optInt("relative_humidity_2m", 0)
    val code = current.optInt("weather_code", 0)
    val isDay = current.optInt("is_day", 1) == 1
    val wind = current.optDouble("wind_speed_10m", 0.0)

    val daily = root.optJSONObject("daily")
    val maxArr = daily?.optJSONArray("temperature_2m_max")
    val minArr = daily?.optJSONArray("temperature_2m_min")
    val maxC = if (maxArr != null && maxArr.length() > 0 && !maxArr.isNull(0)) maxArr.getDouble(0) else null
    val minC = if (minArr != null && minArr.length() > 0 && !minArr.isNull(0)) minArr.getDouble(0) else null

    WeatherPayload(
        temperatureC = tempC,
        apparentTempC = apparentC,
        tempMaxC = maxC,
        tempMinC = minC,
        humidityPercent = humidity,
        windKmh = wind,
        weatherCode = code,
        isDay = isDay,
        condition = mapWmoCodeToCondition(code, isDay),
        locationName = locationName,
        latitude = latitude,
        longitude = longitude,
        fetchedAtMs = nowMs,
    )
}.getOrNull()

internal fun parseOpenMeteoGeocodingListJson(json: String): List<GeocodedLocation> = runCatching {
    val root = JSONObject(json)
    val results = root.optJSONArray("results") ?: return@runCatching emptyList()
    buildList {
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val name = item.optString("name", "").trim()
            if (name.isEmpty()) continue
            val admin = item.optString("admin1", "").trim()
            val country = item.optString("country_code", "").trim()
            val region = when {
                admin.isNotBlank() && country.isNotBlank() -> "$admin, $country"
                admin.isNotBlank() -> admin
                else -> country
            }
            add(
                GeocodedLocation(
                    name = name,
                    region = region,
                    latitude = item.getDouble("latitude"),
                    longitude = item.getDouble("longitude"),
                ),
            )
        }
    }
}.getOrDefault(emptyList())

internal fun parseOpenMeteoGeocodingJson(json: String): GeocodedLocation? =
    parseOpenMeteoGeocodingListJson(json).firstOrNull()
