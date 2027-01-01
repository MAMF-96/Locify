package com.example.data

data class PhotoMetadataInfo(
  val hasGps: Boolean = false,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val altitudeMeters: Double? = null,
  val cameraMake: String? = null,
  val cameraModel: String? = null,
  val lensModel: String? = null,
  val dateTimeOriginal: String? = null,
  val focalLengthMm: Double? = null,
  val fNumber: Double? = null,
  val isoSpeed: Int? = null,
  val exposureTime: String? = null,
  val orientation: Int = 1,
  val imageWidth: Int? = null,
  val imageHeight: Int? = null
)
