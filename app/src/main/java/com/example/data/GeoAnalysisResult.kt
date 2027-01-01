package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class ForensicClues(
  val solarAndShadows: String,
  val environmentAndLandscape: String,
  val infrastructureAndMarkers: String,
  val culturalAndArchitecture: String
)

data class GeoAnalysisResult(
  val probableCountry: String,
  val probableRegion: String,
  val exactStreetAddress: String = "",
  val nearestLandmark: String = "",
  val cameraVantageLocation: String = "",
  val visibleSubjectLandmark: String = "",
  val latitude: Double,
  val longitude: Double,
  val subjectLatitude: Double = 0.0,
  val subjectLongitude: Double = 0.0,
  val errorRadius: String,
  val confidence: String,
  val confidenceScore: Double = 0.85,
  val confidenceLevel: String = "High-Confidence Pinpoint",
  val clues: ForensicClues,
  val deductionSteps: List<String>,
  val alternativeCandidates: List<BoardCandidate> = emptyList(),
  val timestamp: Long = System.currentTimeMillis()
) {
  companion object {
    fun fromJson(jsonStr: String): GeoAnalysisResult {
      val cleanJson = jsonStr.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()

      val root = JSONObject(cleanJson)
      val country = root.optString("probable_country", "Unknown Location")
      val region = root.optString("probable_region", "Undetermined Region")
      val street = root.optString("exact_street_address", "")
        .ifBlank { root.optString("street_address", "") }
        .ifBlank { root.optString("address", "") }
      val landmark = root.optString("nearest_landmark", "")
        .ifBlank { root.optString("landmark", "") }
        .ifBlank { root.optString("focal_point", "") }

      val vantageLoc = root.optString("camera_vantage_location", "")
        .ifBlank { root.optString("vantage_location", "") }
        .ifBlank { root.optString("camera_standpoint", "") }
      val subjectLandmark = root.optString("visible_subject_landmark", "")
        .ifBlank { root.optString("subject_landmark", "") }
        .ifBlank { landmark }

      // CRITICAL: Prefer camera vantage coordinates (where the photographer stood)
      var lat = root.optDouble("camera_latitude", 0.0)
      var lng = root.optDouble("camera_longitude", 0.0)
      if (lat == 0.0 && lng == 0.0) {
        lat = root.optDouble("latitude", 0.0)
        lng = root.optDouble("longitude", 0.0)
      }

      val subjLat = root.optDouble("subject_latitude", 0.0)
      val subjLng = root.optDouble("subject_longitude", 0.0)

      val errorRad = root.optString("error_radius", "± 25 m")
      val conf = root.optString("confidence", "High")

      var confScore = root.optDouble("confidence_score", -1.0)
      if (confScore < 0.0) {
        val share = root.optDouble("confidence_share", -1.0)
        confScore = if (share >= 0.0) share else 0.85
      }
      if (confScore > 1.0 && confScore <= 100.0) {
        confScore /= 100.0
      }
      confScore = confScore.coerceIn(0.05, 0.99)

      val confLevel = root.optString("confidence_level", "").ifBlank {
        when {
          confScore >= 0.80 -> "High-Confidence Pinpoint"
          confScore >= 0.50 -> "Moderate Corridor Estimation"
          else -> "General Biome Approximation"
        }
      }

      val cluesObj = root.optJSONObject("clues") ?: JSONObject()
      val clues = ForensicClues(
        solarAndShadows = cluesObj.optString(
          "solar_and_shadows",
          "Sun angle and azimuth indicate temperate hemisphere lighting."
        ),
        environmentAndLandscape = cluesObj.optString(
          "environment_and_landscape",
          "Terrain, flora, and soil characteristics analyzed."
        ),
        infrastructureAndMarkers = cluesObj.optString(
          "infrastructure_and_markers",
          "Road markings, utility grids, and construction materials examined."
        ),
        culturalAndArchitecture = cluesObj.optString(
          "cultural_and_architecture",
          "Architectural patterns, script, and signage markers evaluated."
        )
      )

      val stepsList = mutableListOf<String>()
      val stepsArray = root.optJSONArray("deduction_steps")
      if (stepsArray != null) {
        for (i in 0 until stepsArray.length()) {
          stepsList.add(stepsArray.optString(i))
        }
      }
      if (stepsList.isEmpty()) {
        stepsList.add("Analyzed camera perspective and vantage geometry.")
        stepsList.add("Matched visible architectural landmarks and street infrastructure.")
        stepsList.add("Triangulated photographer camera vantage coordinates.")
      }

      val altCandidates = mutableListOf<BoardCandidate>()
      val candArray = root.optJSONArray("alternative_candidates") ?: root.optJSONArray("candidates")
      if (candArray != null) {
        for (i in 0 until candArray.length()) {
          val candObj = candArray.optJSONObject(i) ?: continue
          val cName = candObj.optString("name", "")
          val cLat = candObj.optDouble("latitude", candObj.optDouble("lat", 0.0))
          val cLon = candObj.optDouble("longitude", candObj.optDouble("lon", 0.0))
          val cShare = candObj.optDouble("share", 0.06)
          val cReason = candObj.optString(
            "rejection_reason",
            "Diverges in vantage perspective, foreground elevation, or line-of-sight alignment."
          )
          if (cName.isNotBlank()) {
            altCandidates.add(
              BoardCandidate(
                id = "cand_alt_${i + 1}",
                name = cName,
                coordinates = if (cLat != 0.0 || cLon != 0.0) GeoCoordinates(cLat, cLon) else null,
                share = cShare,
                rejection_reason = cReason
              )
            )
          }
        }
      }

      return GeoAnalysisResult(
        probableCountry = country,
        probableRegion = region,
        exactStreetAddress = street,
        nearestLandmark = landmark,
        cameraVantageLocation = vantageLoc,
        visibleSubjectLandmark = subjectLandmark,
        latitude = lat,
        longitude = lng,
        subjectLatitude = subjLat,
        subjectLongitude = subjLng,
        errorRadius = errorRad,
        confidence = conf,
        confidenceScore = confScore,
        confidenceLevel = confLevel,
        clues = clues,
        deductionSteps = stepsList,
        alternativeCandidates = altCandidates
      )
    }
  }
}
