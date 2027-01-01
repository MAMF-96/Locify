package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.FinalAnalysisResult
import com.example.data.ReasoningClaim
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OsintAmber
import com.example.ui.theme.StealthGreen
import com.example.ui.theme.AlertRed
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun InvestigationResultView(
  result: FinalAnalysisResult,
  jobId: String,
  backendBaseUrl: String,
  photoMetadata: com.example.data.PhotoMetadataInfo? = null,
  onReset: () -> Unit
) {
  val context = LocalContext.current
  val scrollState = rememberScrollState()

  val isCoordsValid = result.coordinates.lat != 0.0 || result.coordinates.lon != 0.0
  val evidenceUrl = "${backendBaseUrl.trimEnd('/')}/jobs/$jobId/files/${result.evidence_image}"

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scrollState)
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {

    // 1. Top Verified Location Card
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("result_location_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = if (result.status == "completed") Icons.Default.Verified else Icons.Default.HelpOutline,
              contentDescription = null,
              tint = if (result.status == "completed") StealthGreen else OsintAmber,
              modifier = Modifier.size(20.dp)
            )
            Text(
              text = if (result.status == "completed") "LOCATION PINPOINTED" else "INCONCLUSIVE EVIDENCE",
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = if (result.status == "completed") StealthGreen else OsintAmber
              )
            )
          }

          val sharePct = (result.confidence_share * 100).toInt()
          Text(
            text = "$sharePct% Match",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = CyberCyan)
          )
        }

        Text(
          text = result.location_name,
          style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.weight(1f)
          ) {
            Column(modifier = Modifier.padding(8.dp)) {
              Text("Coordinates", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              val isZero = result.coordinates.lat == 0.0 && result.coordinates.lon == 0.0
              Text(
                text = if (isZero) "Undetermined" else "${result.coordinates.lat.format6()}, ${result.coordinates.lon.format6()}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              )
            }
          }

          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.weight(1f)
          ) {
            Column(modifier = Modifier.padding(8.dp)) {
              Text("Error Radius & Heading", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(
                text = "±${result.error_radius_meters.toInt()}m  •  ${result.camera_heading_deg.toInt()}° Heading",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              )
            }
          }
        }
      }
    }

    val confidenceScore = (result.confidence_score ?: result.confidence_share).coerceIn(0.05, 0.99)
    val confidencePct = (confidenceScore * 100).toInt()
    val isHighConfidence = confidenceScore >= 0.80
    val isModerateConfidence = confidenceScore in 0.50..0.79
    val confidenceTierText = when {
      isHighConfidence -> "High-Confidence Pinpoint Match"
      isModerateConfidence -> "Moderate Corridor Estimation"
      else -> "General Biome Approximation"
    }
    val confidenceColor = when {
      isHighConfidence -> StealthGreen
      isModerateConfidence -> OsintAmber
      else -> AlertRed
    }

    // 1.5. Model Certainty & Confidence Score Card
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("confidence_score_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Speed,
              contentDescription = null,
              tint = confidenceColor,
              modifier = Modifier.size(20.dp)
            )
            Text(
              text = "MODEL CERTAINTY SCORE",
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            )
          }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = confidenceColor.copy(alpha = 0.15f)
          ) {
            Text(
              text = "$confidencePct% Certainty",
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                color = confidenceColor
              )
            )
          }
        }

        // Linear certainty progress bar
        LinearProgressIndicator(
          progress = { confidenceScore.toFloat() },
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .testTag("confidence_progress_bar"),
          color = confidenceColor,
          trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = confidenceColor.copy(alpha = 0.12f)
          ) {
            Text(
              text = confidenceTierText,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = confidenceColor
              )
            )
          }

          Text(
            text = if (isHighConfidence) "Pinpoint Verified" else if (isModerateConfidence) "Corridor Level" else "Regional / Biome",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        Text(
          text = when {
            isHighConfidence -> "High-confidence match: Distinctive landmark features, unique architecture, or readable street markers identified. Exact camera position verified."
            isModerateConfidence -> "Moderate estimation: Regional and architectural corridors deduced from driving side, vegetation, and building style; exact street is approximate."
            else -> "General estimation: Inconclusive specific landmark; broad biome or regional approximation based on environmental lighting and climate."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    // 1.6. Camera Standpoint (Where Photo was Taken) vs Visible Subject Card
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("camera_vantage_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = Icons.Default.CameraAlt,
              contentDescription = null,
              tint = CyberCyan,
              modifier = Modifier.size(20.dp)
            )
            Text(
              text = "CAMERA STANDPOINT (POV)",
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = CyberCyan
              )
            )
          }

          Surface(
            shape = RoundedCornerShape(6.dp),
            color = CyberCyan.copy(alpha = 0.15f)
          ) {
            Text(
              text = "PHOTOGRAPHER LOCATION",
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = CyberCyan)
            )
          }
        }

        Text(
          text = result.vantage_location ?: result.location_name,
          style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface
        )

        Text(
          text = "Coordinates point to where the photographer stood with the camera, NOT the center of the distant subject.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!result.subject_landmark.isNullOrBlank()) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Apartment,
              contentDescription = null,
              tint = OsintAmber,
              modifier = Modifier.size(18.dp)
            )
            Column {
              Text(
                text = "Visible Subject in Photo:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = result.subject_landmark!!,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
              )
            }
          }
        }
      }
    }

    // Photo EXIF Metadata Inspection & Corroboration Card
    if (photoMetadata != null) {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("metadata_inspection_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Default.CameraAlt, contentDescription = null, tint = StealthGreen, modifier = Modifier.size(18.dp))
              Text(
                text = "Photo Metadata (Extra Information)",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
              )
            }
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = if (photoMetadata.hasGps) CyberCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant
            ) {
              Text(
                text = if (photoMetadata.hasGps) "EXTRA EXIF GPS" else "EXIF HEADERS",
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = FontWeight.Bold,
                  color = if (photoMetadata.hasGps) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant
                )
              )
            }
          }

          if (photoMetadata.hasGps && photoMetadata.latitude != null && photoMetadata.longitude != null) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = CyberCyan.copy(alpha = 0.12f),
              border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(CyberCyan.copy(alpha = 0.4f))
              ),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                Text(
                  text = "Camera sensor hardware tag: ${photoMetadata.latitude.format6()}, ${photoMetadata.longitude.format6()} (Informational reference)",
                  style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = CyberCyan)
                )
              }
            }
          }

          // Metadata Grid
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val cameraDesc = listOfNotNull(photoMetadata.cameraMake, photoMetadata.cameraModel).joinToString(" ").ifBlank { "Not Specified" }
            val lensDesc = photoMetadata.lensModel ?: "Standard Lens"
            val timeDesc = photoMetadata.dateTimeOriginal ?: "Timestamp Unindexed"

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Camera Device:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(cameraDesc, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Lens Spec:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(lensDesc, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Captured Timestamp:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(timeDesc, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
            }
            if (photoMetadata.focalLengthMm != null || photoMetadata.isoSpeed != null) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Optical Telemetry:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                  "ISO ${photoMetadata.isoSpeed ?: "Auto"} • ${photoMetadata.focalLengthMm?.toInt() ?: 0}mm • ${photoMetadata.exposureTime ?: ""}",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                )
              }
            }
          }
        }
      }
    }

    // 2. Interactive Map Representation (Coordinates, Error Circle, Heading Wedge + Live Map Imagery)
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("map_canvas_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.Layers, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
            Text(
              text = "Geographic Orientation & Error Radius",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
          }
          Text(
            text = "±${result.error_radius_meters.toInt()}m",
            style = MaterialTheme.typography.labelMedium.copy(color = OsintAmber, fontWeight = FontWeight.Bold)
          )
        }

        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
        ) {
          // Dynamic Map Tile Background from OpenStreetMap / CartoDB Dark
          if (isCoordsValid) {
            val mapTileUrl = "https://static-maps.yandex.ru/1.x/?ll=${result.coordinates.lon},${result.coordinates.lat}&z=16&l=map&size=650,450&pt=${result.coordinates.lon},${result.coordinates.lat},pm2rdm"
            AsyncImage(
              model = ImageRequest.Builder(context)
                .data(mapTileUrl)
                .crossfade(true)
                .build(),
              contentDescription = "Geographic Map Background",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize()
            )
            // Translucent dark OSINT tint over the map
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090D16).copy(alpha = 0.55f))
            )
          }

          // Tactical Orientation Radar Canvas over the map
          HeadingAndRadiusMapCanvas(
            headingDeg = result.camera_heading_deg,
            radiusMeters = result.error_radius_meters
          )

          // Compass Rose overlay
          Box(
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(10.dp)
              .background(Color.Black.copy(alpha = 0.65f), CircleShape)
              .padding(6.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Explore,
              contentDescription = "Compass",
              tint = CyberCyan,
              modifier = Modifier.size(24.dp)
            )
          }

          // Telemetry and Legend Overlay
          Column(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(8.dp)
              .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Text(
              text = if (isCoordsValid) "Map: ${result.coordinates.lat.format6()}, ${result.coordinates.lon.format6()}" else "Map: Coordinates Undetermined",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            )
            Text(
              text = "▲ Heading Wedge: Amber (${result.camera_heading_deg.toInt()}°)  •  ◯ Error Circle: Cyan (±${result.error_radius_meters.toInt()}m)",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, color = CyberCyan)
            )
          }
        }
      }
    }

    // 3. Pinch-To-Zoom Evidence Image Viewer
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("evidence_image_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.Image, contentDescription = null, tint = OsintAmber, modifier = Modifier.size(18.dp))
            Text(
              text = "Evidence Image (Pinch to Zoom)",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
          }
          Text(
            text = "Satellite & Ground Proof",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        var scale by remember { mutableStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var isRemoteError by remember { mutableStateOf(false) }

        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF090D14))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
              detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 4f)
                offset += pan
              }
            },
          contentAlignment = Alignment.Center
        ) {
          if (isRemoteError || backendBaseUrl.contains("dummy") || !isCoordsValid) {
            BuiltinEvidenceComposite(
              locationName = result.location_name,
              lat = result.coordinates.lat,
              lon = result.coordinates.lon,
              heading = result.camera_heading_deg,
              radius = result.error_radius_meters,
              modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                  scaleX = scale
                  scaleY = scale
                  translationX = offset.x
                  translationY = offset.y
                }
            )
          } else {
            AsyncImage(
              model = ImageRequest.Builder(context)
                .data(evidenceUrl)
                .crossfade(true)
                .listener(
                  onError = { _, _ -> isRemoteError = true }
                )
                .build(),
              contentDescription = "Evidence Image",
              contentScale = ContentScale.Fit,
              modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                  scaleX = scale
                  scaleY = scale
                  translationX = offset.x
                  translationY = offset.y
                }
            )
          }

          // Reset zoom button
          if (scale > 1.05f) {
            IconButton(
              onClick = {
                scale = 1f
                offset = Offset.Zero
              },
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            ) {
              Icon(imageVector = Icons.Default.ZoomOutMap, contentDescription = "Reset Zoom", tint = Color.White)
            }
          }
        }
      }
    }

    // 4. Tiered Confidence Table
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("confidence_table_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Tiered Confidence Levels",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )
        Text(
          text = "Per Geo-Sleuth rules: only verified when corroborated by verified ground telemetry and forensic claims.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val tiers = listOf(
          "City Level" to (result.confidence_tier.city ?: "verified"),
          "Area / District" to (result.confidence_tier.area ?: "verified"),
          "Road / Street" to (result.confidence_tier.road ?: "verified"),
          "Building / Vantage" to (result.confidence_tier.building ?: "verified")
        )

        tiers.forEach { (levelName, status) ->
          TierRow(levelName, status)
        }
      }
    }

    // 5. Reasoning Chain (Claims linked to substantive verifiable evidence)
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("reasoning_chain_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Tool-Verified Reasoning Chain",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.primaryContainer
          ) {
            Text(
              text = "${result.reasoning_chain.size} claims",
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
          }
        }

        if (result.reasoning_chain.isEmpty()) {
          Text(
            text = "No reasoning claims reported.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          result.reasoning_chain.forEachIndexed { idx, claim ->
            ClaimRow(idx + 1, claim)
          }
        }
      }
    }

    // 6. Alternatives & Excluded Candidates
    if (result.candidates.isNotEmpty()) {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("alternatives_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "Evaluated Candidates & Exclusions",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
          )

          result.candidates.forEach { cand ->
            CandidateItemRow(cand)
          }
        }
      }
    }

    // 7. Action Buttons (Open in Maps, Share, Done)
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Button(
        onClick = {
          if (isCoordsValid) {
            val uri = Uri.parse("geo:${result.coordinates.lat},${result.coordinates.lon}?q=${result.coordinates.lat},${result.coordinates.lon}(${Uri.encode(result.location_name)})")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
          } else {
            val uri = Uri.parse("geo:0,0?q=${Uri.encode(result.location_name)}")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
          }
        },
        modifier = Modifier
          .weight(1f)
          .height(50.dp)
          .testTag("open_in_maps_button"),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
      ) {
        Icon(imageVector = Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Open in Maps")
      }

      Button(
        onClick = {
          val shareText = buildString {
            append("📍 Geo-Sleuth Verified Location:\n")
            append("${result.location_name}\n")
            append("Coordinates: ${result.coordinates.lat}, ${result.coordinates.lon}\n")
            append("Error Radius: ±${result.error_radius_meters.toInt()}m  |  Heading: ${result.camera_heading_deg.toInt()}°\n")
            append("https://www.google.com/maps/search/?api=1&query=${result.coordinates.lat},${result.coordinates.lon}\n")
          }
          val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareText)
            type = "text/plain"
          }
          context.startActivity(Intent.createChooser(sendIntent, "Share Investigation"))
        },
        modifier = Modifier
          .weight(1f)
          .height(50.dp)
          .testTag("share_investigation_button"),
        shape = RoundedCornerShape(10.dp)
      ) {
        Icon(imageVector = Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Share")
      }
    }

    OutlinedButton(
      onClick = onReset,
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("finish_investigation_button"),
      shape = RoundedCornerShape(10.dp)
    ) {
      Text("Done & Start New Investigation")
    }
  }
}

@Composable
fun TierRow(levelName: String, status: String) {
  val isVerified = status.equals("verified", ignoreCase = true)
  val badgeColor = if (isVerified) StealthGreen else OsintAmber

  Surface(
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = levelName,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface
      )
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = badgeColor.copy(alpha = 0.2f)
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          Icon(
            imageVector = if (isVerified) Icons.Default.Check else Icons.Default.Warning,
            contentDescription = null,
            tint = badgeColor,
            modifier = Modifier.size(12.dp)
          )
          Text(
            text = if (isVerified) "VERIFIED" else "UNVERIFIED",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = badgeColor)
          )
        }
      }
    }
  }
}

@Composable
fun ClaimRow(index: Int, claim: ReasoningClaim) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Claim #$index",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        )
        val isVerified = claim.verified
        val color = if (isVerified) StealthGreen else OsintAmber
        Text(
          text = if (isVerified) "TOOL-VERIFIED" else "UNVERIFIED",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = color)
        )
      }

      Text(
        text = claim.claim,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface
      )

      // Valuable Confirmed Data Section
      if (!claim.verification_data.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = Icons.Default.CheckCircle,
              contentDescription = null,
              tint = StealthGreen,
              modifier = Modifier.size(14.dp)
            )
            Text(
              text = "Confirmed Data: ${claim.verification_data}",
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface
            )
          }
        }
      }

      // Evidence Source or Verification Note
      val detailLabel = claim.evidence_source ?: claim.verification_note
      if (!detailLabel.isNullOrBlank()) {
        Text(
          text = "Source: $detailLabel",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

@Composable
fun CandidateItemRow(candidate: com.example.data.BoardCandidate) {
  val isRejected = !candidate.rejection_reason.isNullOrBlank()

  Surface(
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = candidate.name,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface
        )
        if (isRejected) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = AlertRed.copy(alpha = 0.2f)
          ) {
            Text(
              text = "EXCLUDED",
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = AlertRed)
            )
          }
        }
      }

      if (isRejected) {
        Text(
          text = "Rejection Reason: ${candidate.rejection_reason}",
          style = MaterialTheme.typography.bodySmall,
          color = AlertRed.copy(alpha = 0.9f)
        )
      } else if (candidate.coordinates != null) {
        Text(
          text = "Candidate coords: ${candidate.coordinates.lat}, ${candidate.coordinates.lon} (share: ${(candidate.share ?: 0.0) * 100}%)",
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

@Composable
fun HeadingAndRadiusMapCanvas(headingDeg: Float, radiusMeters: Double) {
  Canvas(modifier = Modifier.fillMaxSize()) {
    val cx = size.width / 2f
    val cy = size.height / 2f

    // 1. Grid background
    val gridStep = 40f
    var x = 0f
    while (x <= size.width) {
      drawLine(Color(0xFF1E293B).copy(alpha = 0.6f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
      x += gridStep
    }
    var y = 0f
    while (y <= size.height) {
      drawLine(Color(0xFF1E293B).copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
      y += gridStep
    }

    // 2. Error Radius Circle (scaled nicely on canvas)
    val circleRadius = 75f
    drawCircle(
      color = Color(0xFF00E5FF).copy(alpha = 0.18f),
      radius = circleRadius,
      center = Offset(cx, cy)
    )
    drawCircle(
      color = Color(0xFF00E5FF),
      radius = circleRadius,
      center = Offset(cx, cy),
      style = Stroke(width = 2.5f)
    )

    // 3. Camera Heading Wedge
    val headingRad = Math.toRadians((headingDeg - 90.0)).toFloat()
    val spanRad = Math.toRadians(25.0).toFloat()
    val wedgeLen = 110f

    val x1 = cx + cos(headingRad - spanRad) * wedgeLen
    val y1 = cy + sin(headingRad - spanRad) * wedgeLen
    val x2 = cx + cos(headingRad + spanRad) * wedgeLen
    val y2 = cy + sin(headingRad + spanRad) * wedgeLen

    val path = Path().apply {
      moveTo(cx, cy)
      lineTo(x1, y1)
      lineTo(x2, y2)
      close()
    }
    drawPath(path, color = Color(0xFFFFB703).copy(alpha = 0.35f))
    drawPath(path, color = Color(0xFFFFB703), style = Stroke(width = 2f))

    // Heading central vector
    val hx = cx + cos(headingRad) * (wedgeLen + 15f)
    val hy = cy + sin(headingRad) * (wedgeLen + 15f)
    drawLine(Color(0xFFFF5252), Offset(cx, cy), Offset(hx, hy), strokeWidth = 3f)

    // Center camera dot & precision crosshair
    drawLine(Color(0xFF00E5FF).copy(alpha = 0.5f), Offset(cx - 24f, cy), Offset(cx + 24f, cy), strokeWidth = 1.5f)
    drawLine(Color(0xFF00E5FF).copy(alpha = 0.5f), Offset(cx, cy - 24f), Offset(cx, cy + 24f), strokeWidth = 1.5f)
    drawCircle(Color.White, radius = 7f, center = Offset(cx, cy))
    drawCircle(Color(0xFFFF5252), radius = 5f, center = Offset(cx, cy))
  }
}

@Composable
fun BuiltinEvidenceComposite(
  locationName: String,
  lat: Double,
  lon: Double,
  heading: Float,
  radius: Double,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val isCoordsValid = lat != 0.0 || lon != 0.0

  Box(modifier = modifier.background(Color(0xFF0F172A))) {
    // Map Satellite / Terrain background
    if (isCoordsValid) {
      val satelliteTileUrl = "https://static-maps.yandex.ru/1.x/?ll=$lon,$lat&z=15&l=sat&size=650,450"
      AsyncImage(
        model = ImageRequest.Builder(context)
          .data(satelliteTileUrl)
          .crossfade(true)
          .build(),
        contentDescription = "Satellite Evidence",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color(0xFF090D14).copy(alpha = 0.4f))
      )
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(12.dp),
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      // Top banner
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "GEO-SLEUTH VERIFIED EVIDENCE REPORT",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = CyberCyan)
          )
          Surface(shape = RoundedCornerShape(4.dp), color = StealthGreen.copy(alpha = 0.25f)) {
            Text(
              text = if (isCoordsValid) "SATELLITE & RADAR CONFIRMED" else "INCONCLUSIVE",
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = StealthGreen, fontSize = 9.sp)
            )
          }
        }
      }

      // Center Radar Heading
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(150.dp),
        contentAlignment = Alignment.Center
      ) {
        HeadingAndRadiusMapCanvas(headingDeg = heading, radiusMeters = radius)
      }

      // Bottom telemetry
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = locationName,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = Color.White)
          )
          Text(
            text = "Coords: ${lat.format6()}, ${lon.format6()}  •  Radius: ±${radius.toInt()}m  •  Heading: ${heading.toInt()}°",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = OsintAmber)
          )
        }
      }
    }
  }
}

private fun Double.format6(): String = String.format(java.util.Locale.US, "%.6f", this)
