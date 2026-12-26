package com.statusisland.app.features.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherModelsTest {

    @Test
    fun `maps WMO weather codes across day and night`() {
        assertEquals(WeatherCondition.CLEAR_DAY, mapWmoCodeToCondition(0, isDay = true))
        assertEquals(WeatherCondition.CLEAR_NIGHT, mapWmoCodeToCondition(0, isDay = false))
        assertEquals(WeatherCondition.PARTLY_CLOUDY_DAY, mapWmoCodeToCondition(2, isDay = true))
        assertEquals(WeatherCondition.PARTLY_CLOUDY_NIGHT, mapWmoCodeToCondition(2, isDay = false))
        assertEquals(WeatherCondition.CLOUDY, mapWmoCodeToCondition(3, isDay = true))
        assertEquals(WeatherCondition.FOG, mapWmoCodeToCondition(45, isDay = true))
        assertEquals(WeatherCondition.DRIZZLE, mapWmoCodeToCondition(53, isDay = true))
        assertEquals(WeatherCondition.RAIN, mapWmoCodeToCondition(63, isDay = false))
        assertEquals(WeatherCondition.SNOW, mapWmoCodeToCondition(75, isDay = true))
        assertEquals(WeatherCondition.THUNDERSTORM, mapWmoCodeToCondition(95, isDay = false))
    }

    @Test
    fun `parses Open-Meteo forecast JSON and formats Celsius and Fahrenheit`() {
        val sampleJson = """
            {
              "current": {
                "temperature_2m": 22.4,
                "apparent_temperature": 24.1,
                "relative_humidity_2m": 61,
                "weather_code": 61,
                "is_day": 1,
                "wind_speed_10m": 16.0
              },
              "daily": {
                "temperature_2m_max": [26.2],
                "temperature_2m_min": [17.8]
              }
            }
        """.trimIndent()

        val parsed = parseOpenMeteoForecastJson(
            json = sampleJson,
            locationName = "Madrid, ES",
            latitude = 40.4168,
            longitude = -3.7038,
            nowMs = 123_456L,
        )

        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(WeatherCondition.RAIN, parsed.condition)
        assertEquals("22°", parsed.formatTemp(useFahrenheit = false))
        assertEquals("72°", parsed.formatTemp(useFahrenheit = true))
        assertEquals("26°", parsed.formatTemp(useFahrenheit = false, tempC = parsed.tempMaxC!!))
        assertEquals("18°", parsed.formatTemp(useFahrenheit = false, tempC = parsed.tempMinC!!))
        assertEquals("16 km/h", parsed.formatWind(useFahrenheit = false))
        assertEquals("10 mph", parsed.formatWind(useFahrenheit = true))
        assertEquals(61, parsed.humidityPercent)
    }

    @Test
    fun `parses Open-Meteo geocoding JSON and handles empty results`() {
        val found = parseOpenMeteoGeocodingJson(
            """
            {
              "results": [
                {
                  "name": "Bogotá",
                  "admin1": "Bogotá D.C.",
                  "country_code": "CO",
                  "latitude": 4.6097,
                  "longitude": -74.0817
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(found)
        assertEquals("Bogotá", found?.name)
        assertEquals("Bogotá, Bogotá D.C., CO", found?.displayLabel)

        val empty = parseOpenMeteoGeocodingJson("""{ "results": [] }""")
        assertNull(empty)

        val multiple = parseOpenMeteoGeocodingListJson(
            """
            {
              "results": [
                { "name": "Madrid", "admin1": "Comunidad de Madrid", "country_code": "ES", "latitude": 40.4168, "longitude": -3.7038 },
                { "name": "Madrid", "admin1": "Cundinamarca", "country_code": "CO", "latitude": 4.7324, "longitude": -74.2642 }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(2, multiple.size)
        assertEquals("Madrid, Comunidad de Madrid, ES", multiple[0].displayLabel)
        assertEquals("Madrid, Cundinamarca, CO", multiple[1].displayLabel)
    }

    @Test
    fun `serializes and restores cached weather payload`() {
        val original = WeatherPayload(
            temperatureC = 19.6,
            apparentTempC = 18.9,
            tempMaxC = 23.0,
            tempMinC = 14.0,
            humidityPercent = 52,
            windKmh = 9.5,
            weatherCode = 0,
            isDay = false,
            condition = WeatherCondition.CLEAR_NIGHT,
            locationName = "Lima, PE",
            latitude = -12.0464,
            longitude = -77.0428,
            fetchedAtMs = 999_999L,
        )

        val restored = WeatherPayload.fromCacheJson(original.toCacheJson())
        assertNotNull(restored)
        assertEquals(original.temperatureC, restored!!.temperatureC, 0.001)
        assertEquals(original.condition, restored.condition)
        assertEquals(original.locationName, restored.locationName)
        assertEquals(original.isDay, restored.isDay)
    }
}
