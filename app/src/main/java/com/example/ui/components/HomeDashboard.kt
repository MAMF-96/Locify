package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OsintAmber
import com.example.ui.theme.StealthGreen
import com.example.ui.theme.AlertRed
import com.example.viewmodel.ServerHealthState

@Composable
fun HomeDashboard(
  selectedBitmap: Bitmap?,
  userHint: String,
  hasConsent: Boolean,
  errorMessage: String?,
  serverHealth: ServerHealthState,
  photoMetadata: com.example.data.PhotoMetadataInfo? = null,
  onPickPhoto: () -> Unit,
  onTakePhoto: () -> Unit,
  onClearPhoto: () -> Unit,
  onLoadSample: (Bitmap, String) -> Unit,
  onHintChanged: (String) -> Unit,
  onConsentChanged: (Boolean) -> Unit,
  onStartInvestigation: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenServerSettings: () -> Unit,
  onToggleBuiltinMode: (Boolean) -> Unit = {}
) {
  val scrollState = rememberScrollState()

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scrollState)
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {

    // 1. Responsible-Use Ethics Banner (From geo-sleuth README)
    Card(
      colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
      ),
      border = CardDefaults.outlinedCardBorder().copy(
        brush = androidx.compose.ui.graphics.SolidColor(OsintAmber.copy(alpha = 0.5f))
      ),
      shape = RoundedCornerShape(12.dp)
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
      ) {
        Icon(
          imageVector = Icons.Default.Security,
          contentDescription = null,
          tint = OsintAmber,
          modifier = Modifier.size(24.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = stringResource(R.string.responsible_use_title),
            style = MaterialTheme.typography.titleSmall.copy(
              fontWeight = FontWeight.Bold,
              color = OsintAmber
            )
          )
          Text(
            text = stringResource(R.string.responsible_use_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    // 2. Privacy & Data Handling Notice
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
      border = CardDefaults.outlinedCardBorder().copy(
        brush = androidx.compose.ui.graphics.SolidColor(CyberCyan.copy(alpha = 0.3f))
      )
    ) {
      Row(
        modifier = Modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(
          imageVector = Icons.Default.Lock,
          contentDescription = null,
          tint = CyberCyan,
          modifier = Modifier.size(18.dp)
        )
        Text(
          text = stringResource(R.string.privacy_notice),
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    // Engine Mode & Connectivity Banner
    if (serverHealth.isBuiltinMode) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = StealthGreen.copy(alpha = 0.12f),
        border = CardDefaults.outlinedCardBorder().copy(
          brush = androidx.compose.ui.graphics.SolidColor(StealthGreen.copy(alpha = 0.4f))
        ),
        modifier = Modifier
          .fillMaxWidth()
          .clickable { onOpenServerSettings() }
          .testTag("builtin_engine_banner")
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(
              imageVector = Icons.Default.OfflineBolt,
              contentDescription = null,
              tint = StealthGreen,
              modifier = Modifier.size(20.dp)
            )
            Column {
              Text(
                text = "Engine: Built-in Geo-Sleuth (On-Device)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = StealthGreen)
              )
              Text(
                text = "All 28 tools active • Standalone execution • No server required",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = "Settings",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
        }
      }
    } else if (!serverHealth.isConnected) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = AlertRed.copy(alpha = 0.12f),
        border = CardDefaults.outlinedCardBorder().copy(
          brush = androidx.compose.ui.graphics.SolidColor(AlertRed.copy(alpha = 0.4f))
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("remote_offline_banner")
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.CloudOff,
              contentDescription = null,
              tint = AlertRed,
              modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Remote FastAPI Server Not Connected",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = AlertRed)
              )
              Text(
                text = "Use the autonomous Built-in Engine to run geolocation on-device.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          Button(
            onClick = { onToggleBuiltinMode(true) },
            modifier = Modifier
              .fillMaxWidth()
              .height(38.dp)
              .testTag("switch_to_builtin_button"),
            colors = ButtonDefaults.buttonColors(
              containerColor = StealthGreen,
              contentColor = Color.Black
            ),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(imageVector = Icons.Default.OfflineBolt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Switch to Built-in Engine (Autonomous)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
          }
        }
      }
    }

    // 3. Photo Picker / Preview Card
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("photo_selection_card"),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(
          text = "Target Photograph",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        )

        if (selectedBitmap != null) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(240.dp)
              .clip(RoundedCornerShape(10.dp))
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
              .background(Color.Black)
          ) {
            Image(
              bitmap = selectedBitmap.asImageBitmap(),
              contentDescription = "Selected Photo Preview",
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.Fit
            )

            // Clear photo button overlay
            IconButton(
              onClick = onClearPhoto,
              modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                .testTag("clear_photo_button")
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear Photo",
                tint = Color.White
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            OutlinedButton(
              onClick = onPickPhoto,
              modifier = Modifier.weight(1f)
            ) {
              Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Change")
            }
          }

          // Real-time Photo Metadata Inspection Card (exif.py)
          if (photoMetadata != null) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(
                  if (photoMetadata.hasGps) StealthGreen.copy(alpha = 0.6f) else CyberCyan.copy(alpha = 0.35f)
                )
              ),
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
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                      imageVector = if (photoMetadata.hasGps) Icons.Default.GpsFixed else Icons.Default.Info,
                      contentDescription = null,
                      tint = if (photoMetadata.hasGps) StealthGreen else CyberCyan,
                      modifier = Modifier.size(16.dp)
                    )
                    Text(
                      text = "EXIF Metadata Extracted",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                  }
                  Text(
                    text = if (photoMetadata.hasGps) "GPS AVAILABLE" else "NO GPS EMBEDDED",
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold,
                      color = if (photoMetadata.hasGps) StealthGreen else OsintAmber
                    )
                  )
                }

                if (photoMetadata.hasGps && photoMetadata.latitude != null && photoMetadata.longitude != null) {
                  Text(
                    text = "GPS Coordinates: ${String.format(java.util.Locale.US, "%.5f", photoMetadata.latitude)}, ${String.format(java.util.Locale.US, "%.5f", photoMetadata.longitude)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontWeight = FontWeight.Bold),
                    color = StealthGreen
                  )
                }

                val cam = listOfNotNull(photoMetadata.cameraMake, photoMetadata.cameraModel).joinToString(" ").ifBlank { null }
                if (cam != null) {
                  Text(
                    text = "Device: $cam",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                if (photoMetadata.dateTimeOriginal != null) {
                  Text(
                    text = "Timestamp: ${photoMetadata.dateTimeOriginal}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          }
        } else {
          // Empty State Picker Box
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(180.dp)
              .clip(RoundedCornerShape(10.dp))
              .border(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp)
              )
              .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
              .clickable { onPickPhoto() }
              .testTag("pick_photo_area"),
            contentAlignment = Alignment.Center
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(
                imageVector = Icons.Default.AddPhotoAlternate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
              )
              Text(
                text = "Tap to pick photo from device",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "JPG, PNG supported • Photo Picker (0-permission)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          // Diverse sample photo testing options (EXIF Stripped benchmarks)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Or test with sample benchmark photo (EXIF stripped):",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedButton(
                onClick = {
                  val sampleBmp = createMockSampleLandmark("fuji")
                  onLoadSample(sampleBmp, "Mount Fuji volcanic cone seen from Yamanashi lake vantage, Japan.")
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("load_sample_fuji"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
              ) {
                Text("🗻 Japan", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
              }

              OutlinedButton(
                onClick = {
                  val sampleBmp = createMockSampleLandmark("colosseum")
                  onLoadSample(sampleBmp, "Colosseum Flavian Amphitheatre exterior arched facade, Rome, Italy.")
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("load_sample_rome"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
              ) {
                Text("🏛️ Rome", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
              }

              OutlinedButton(
                onClick = {
                  val sampleBmp = createMockSampleLandmark("eiffel")
                  onLoadSample(sampleBmp, "Eiffel Tower Champ de Mars park vantage point, Paris, France.")
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("load_sample_eiffel"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
              ) {
                Text("🗼 Paris", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
              }
            }
          }
        }
      }
    }

    // 4. Optional Clues / Hints Input
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = RoundedCornerShape(14.dp)
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "Optional Context or Clues",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        )
        Text(
          text = "Add any known region, year, visible signage, or background hints to guide the candidate board.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
          value = userHint,
          onValueChange = onHintChanged,
          placeholder = { Text("e.g., European city trip, photo taken circa 2023...") },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hint_input_field"),
          minLines = 2,
          maxLines = 4
        )
      }
    }

    // 5. Required Responsible-Use Checkbox
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
      modifier = Modifier
        .fillMaxWidth()
        .clickable { onConsentChanged(!hasConsent) }
        .testTag("consent_checkbox_container")
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Checkbox(
          checked = hasConsent,
          onCheckedChange = { onConsentChanged(it) },
          modifier = Modifier.testTag("consent_checkbox")
        )
        Text(
          text = stringResource(R.string.permission_checkbox),
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface
        )
      }
    }

    // Error Alert Banner
    if (!errorMessage.isNullOrBlank()) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(10.dp)
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer
          )
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer
          )
        }
      }
    }

    // 6. Primary Action: Start Investigation
    Button(
      onClick = onStartInvestigation,
      enabled = selectedBitmap != null && hasConsent,
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
        .testTag("start_investigation_button"),
      shape = RoundedCornerShape(12.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
      )
    ) {
      Icon(imageVector = Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = stringResource(R.string.find_location),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
      )
    }

    // Past investigations footer card
    OutlinedCard(
      onClick = onOpenHistory,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("view_history_card"),
      shape = RoundedCornerShape(12.dp)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Icon(imageVector = Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(
            text = "Past Geolocation Investigations",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
          )
        }
        Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

/**
 * Creates a synthetic clean landmark test photo (EXIF stripped) for instant verification.
 */
private fun createMockSampleLandmark(type: String = "fuji"): Bitmap {
  val width = 800
  val height = 600
  val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bmp)

  when (type) {
    "fuji" -> {
      // Sky blue
      canvas.drawRect(0f, 0f, width.toFloat(), 380f, Paint().apply { color = android.graphics.Color.rgb(135, 206, 250) })
      // Lake water
      canvas.drawRect(0f, 380f, width.toFloat(), height.toFloat(), Paint().apply { color = android.graphics.Color.rgb(30, 100, 160) })
      // Red Rising Sun
      canvas.drawCircle(660f, 120f, 45f, Paint().apply { color = android.graphics.Color.rgb(220, 40, 40) })
      // Fuji Mountain base
      val mtnPath = android.graphics.Path().apply {
        moveTo(400f, 110f)
        lineTo(140f, 380f)
        lineTo(660f, 380f)
        close()
      }
      canvas.drawPath(mtnPath, Paint().apply { color = android.graphics.Color.rgb(45, 65, 90) })
      // White snow cap
      val snowPath = android.graphics.Path().apply {
        moveTo(400f, 110f)
        lineTo(320f, 210f)
        lineTo(480f, 210f)
        close()
      }
      canvas.drawPath(snowPath, Paint().apply { color = android.graphics.Color.WHITE })
    }
    "colosseum" -> {
      // Warm Mediterranean sky
      canvas.drawRect(0f, 0f, width.toFloat(), 340f, Paint().apply { color = android.graphics.Color.rgb(175, 215, 245) })
      // Paved piazza ground
      canvas.drawRect(0f, 340f, width.toFloat(), height.toFloat(), Paint().apply { color = android.graphics.Color.rgb(180, 160, 130) })
      // Sun
      canvas.drawCircle(150f, 90f, 35f, Paint().apply { color = android.graphics.Color.rgb(255, 215, 0) })
      // Colosseum travertine curved wall
      val wallPaint = Paint().apply { color = android.graphics.Color.rgb(210, 180, 140) }
      canvas.drawRoundRect(150f, 150f, 650f, 340f, 20f, 20f, wallPaint)
      // Arches
      val archPaint = Paint().apply { color = android.graphics.Color.rgb(90, 70, 50) }
      for (i in 0..5) {
        val x = 200f + i * 70f
        canvas.drawRoundRect(x, 220f, x + 40f, 320f, 15f, 15f, archPaint)
        canvas.drawRoundRect(x + 5f, 170f, x + 35f, 205f, 10f, 10f, archPaint)
      }
    }
    else -> {
      // Paris / Eiffel
      canvas.drawRect(0f, 0f, width.toFloat(), 350f, Paint().apply { color = android.graphics.Color.rgb(135, 206, 235) })
      canvas.drawRect(0f, 350f, width.toFloat(), height.toFloat(), Paint().apply { color = android.graphics.Color.rgb(34, 139, 34) })
      val towerPaint = Paint().apply {
        color = android.graphics.Color.rgb(70, 70, 75)
        style = Paint.Style.FILL
      }
      val path = android.graphics.Path().apply {
        moveTo(400f, 50f)
        lineTo(330f, 350f)
        lineTo(470f, 350f)
        close()
      }
      canvas.drawPath(path, towerPaint)
      canvas.drawCircle(650f, 100f, 40f, Paint().apply { color = android.graphics.Color.rgb(255, 215, 0) })
    }
  }

  return bmp
}
