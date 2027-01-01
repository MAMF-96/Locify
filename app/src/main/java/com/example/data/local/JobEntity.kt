package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "investigation_jobs")
data class JobEntity(
  @PrimaryKey val jobId: String,
  val createdAt: Long,
  val status: String,
  val locationName: String? = null,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val errorRadiusMeters: Double? = null,
  val cameraHeadingDeg: Float? = null,
  val confidenceShare: Double? = null,
  val cityConfidence: String? = null,
  val areaConfidence: String? = null,
  val roadConfidence: String? = null,
  val buildingConfidence: String? = null,
  val hint: String? = null,
  val photoUriString: String? = null,
  val resultJson: String? = null,
  val evidenceImageUrl: String? = null,
  val reasoningClaimsJson: String? = null
)
