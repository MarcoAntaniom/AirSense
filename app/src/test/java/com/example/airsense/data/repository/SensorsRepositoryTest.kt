package com.example.airsense.data.repository

import com.example.airsense.data.models.AirQualityMetrics
import com.example.airsense.data.models.SensorDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsRepositoryTest {

    private val repository = SensorsRepository()

    private fun device(reading: String = "22 °C", battery: Int = 90) = SensorDevice(
        id = "x", name = "n", type = "t", batteryLevel = battery, isOnline = true, lastReading = reading
    )

    @Test
    fun sanitizeSensor_nanReading_marksOffline() {
        val result = repository.sanitizeSensor(device("NaN °C"))
        assertFalse(result.isOnline)
        assertEquals("Error Lectura (NaN)", result.lastReading)
    }

    @Test
    fun sanitizeSensor_nullReading_marksOffline() {
        val result = repository.sanitizeSensor(device("null ppm"))
        assertFalse(result.isOnline)
    }

    @Test
    fun sanitizeSensor_invalidBattery_marksOffline() {
        val result = repository.sanitizeSensor(device(battery = 150))
        assertFalse(result.isOnline)
        assertEquals("Error Batería", result.lastReading)
    }

    @Test
    fun sanitizeSensor_validDevice_isUnchanged() {
        val d = device()
        assertEquals(d, repository.sanitizeSensor(d))
    }

    @Test
    fun sanitizeMetrics_correctsInvalidValues() {
        val result = repository.sanitizeMetrics(
            AirQualityMetrics(
                aqi = -10,
                temperature = Float.NaN,
                humidity = 150f,
                co2 = -200,
                pm25 = -5f
            )
        )
        assertEquals(0, result.aqi)
        assertEquals(22.4f, result.temperature, 0.001f)
        assertEquals(100f, result.humidity, 0.001f)
        assertEquals(0, result.co2)
        assertEquals(0f, result.pm25, 0.001f)
    }

    @Test
    fun generateSensorsFromMetrics_createsSevenSensors() {
        val list = repository.generateSensorsFromMetrics(AirQualityMetrics(), isOnline = true)
        assertEquals(7, list.size)
        assertEquals((1..7).map { "sns_0$it" }, list.map { it.id })
        assertTrue(list.all { it.isOnline })
    }

    @Test
    fun generateSensorsFromMetrics_formatsTemperatureUnits() {
        val metrics = AirQualityMetrics(temperature = 20f)
        val celsius = repository.generateSensorsFromMetrics(metrics, true, useFahrenheit = false)
        assertEquals("20.0 °C", celsius.first { it.id == "sns_05" }.lastReading)
        val fahrenheit = repository.generateSensorsFromMetrics(metrics, true, useFahrenheit = true)
        assertEquals("68.0 °F", fahrenheit.first { it.id == "sns_05" }.lastReading)
    }
}
