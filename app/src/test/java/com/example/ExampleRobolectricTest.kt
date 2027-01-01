package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.GeoAnalysisResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("GeoSleuth", appName)
  }

  @Test
  fun `parse geo analysis result json with street precision`() {
    val sampleJson = """
      {
        "probable_country": "Japan",
        "probable_region": "Kyoto Prefecture",
        "exact_street_address": "Gion Shirakawa, Higashiyama Ward",
        "nearest_landmark": "Tatsumi Bridge",
        "latitude": 35.005822,
        "longitude": 135.774431,
        "error_radius": "± 10 m",
        "confidence": "High",
        "clues": {
          "solar_and_shadows": "Northern hemisphere afternoon light",
          "environment_and_landscape": "Japanese cedar and weeping willow",
          "infrastructure_and_markers": "Japanese utility poles and asphalt markings",
          "cultural_and_architecture": "Traditional wooden machiya architecture"
        },
        "deduction_steps": [
          "Identified Japanese architectural elements",
          "Analyzed vegetation and canal stone banks",
          "Pinpointed Tatsumi Bridge intersection"
        ]
      }
    """.trimIndent()

    val result = GeoAnalysisResult.fromJson(sampleJson)
    assertEquals("Japan", result.probableCountry)
    assertEquals("Kyoto Prefecture", result.probableRegion)
    assertEquals("Gion Shirakawa, Higashiyama Ward", result.exactStreetAddress)
    assertEquals("Tatsumi Bridge", result.nearestLandmark)
    assertEquals(35.005822, result.latitude, 0.000001)
    assertEquals(135.774431, result.longitude, 0.000001)
    assertEquals("High", result.confidence)
    assertEquals(3, result.deductionSteps.size)
    assertNotNull(result.clues.solarAndShadows)
  }
}
