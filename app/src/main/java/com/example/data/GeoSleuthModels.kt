package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class JobCreatedResponse(
  val job_id: String,
  val status: String
)

@JsonClass(generateAdapter = true)
data class GeoCoordinates(
  val lat: Double,
  val lon: Double
)

@JsonClass(generateAdapter = true)
data class ConfidenceTier(
  val city: String? = "unverified",
  val area: String? = "unverified",
  val road: String? = "unverified",
  val building: String? = "unverified"
)

@JsonClass(generateAdapter = true)
data class ReasoningClaim(
  val claim: String,
  val tool_command: String,
  val produced_file: String,
  val verified: Boolean = false,
  val verification_note: String? = null,
  val verification_data: String? = null,
  val evidence_source: String? = null
)

@JsonClass(generateAdapter = true)
data class BoardCandidate(
  val id: String? = null,
  val name: String,
  val coordinates: GeoCoordinates? = null,
  val share: Double? = null,
  val supporting_evidence: List<String>? = null,
  val rejection_reason: String? = null
)

@JsonClass(generateAdapter = true)
data class TopCandidate(
  val id: String? = null,
  val name: String,
  val coordinates: GeoCoordinates? = null,
  val error_radius_m: Double? = 50.0,
  val camera_heading_deg: Float? = 0.0f,
  val confidence_share: Double? = 0.5,
  val confidence_tier: ConfidenceTier? = null
)

@JsonClass(generateAdapter = true)
data class BoardData(
  val top_candidate: TopCandidate? = null,
  val candidates: List<BoardCandidate>? = emptyList(),
  val reasoning_chain: List<ReasoningClaim>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class FinalAnalysisResult(
  val status: String = "completed",
  val location_name: String,
  val coordinates: GeoCoordinates,
  val error_radius_meters: Double = 50.0,
  val camera_heading_deg: Float = 0.0f,
  val confidence_share: Double = 0.85,
  val confidence_tier: ConfidenceTier = ConfidenceTier(),
  val evidence_image: String = "evidence.jpg",
  val reasoning_chain: List<ReasoningClaim> = emptyList(),
  val candidates: List<BoardCandidate> = emptyList(),
  val vantage_location: String? = null,
  val subject_landmark: String? = null,
  val confidence_score: Double? = null,
  val confidence_level: String? = null
)

@JsonClass(generateAdapter = true)
data class JobStatusResponse(
  val job_id: String,
  val status: String,
  val result: FinalAnalysisResult? = null,
  val board: BoardData? = null
)

@JsonClass(generateAdapter = true)
data class HealthResponse(
  val status: String,
  val service: String? = null,
  val scripts_available_count: Int? = 0,
  val scripts_allowlist: List<String>? = emptyList(),
  val diagnostics: Map<String, Any?>? = emptyMap()
)

data class TimelineStep(
  val id: String,
  val title: String,
  val detail: String,
  val timestamp: Long,
  val type: StepType,
  val isCompleted: Boolean = true
)

enum class StepType {
  INTAKE,
  SUN_SHADOW,
  OSM_GEOMETRY,
  SATELLITE_SCAN,
  STREET_VIEW,
  FEATURE_MATCH,
  EVIDENCE_RENDER,
  VERIFICATION,
  SYSTEM_INFO
}
