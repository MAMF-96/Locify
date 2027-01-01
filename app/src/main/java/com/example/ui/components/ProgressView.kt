package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.StepType
import com.example.data.TimelineStep
import com.example.data.TopCandidate
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OsintAmber
import com.example.ui.theme.StealthGreen
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ProgressView(
  jobId: String,
  steps: List<TimelineStep>,
  topCandidate: TopCandidate?,
  onCancelJob: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {

    // 1. Top Header Card with Job ID & Progress Indicator
    Card(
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.5.dp,
              color = CyberCyan
            )
            Text(
              text = "Investigating Photo...",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
          }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer
          ) {
            Text(
              text = "Live SSE",
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
              )
            )
          }
        }

        Text(
          text = "Job ID: $jobId",
          style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        )

        // Resilient Background Execution Notice
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = null,
            tint = CyberCyan,
            modifier = Modifier.size(16.dp)
          )
          Text(
            text = "Jobs run on backend. You can safely close or background the app — you will receive a push notification when complete.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    // 2. Current Top Candidate Spotlight Card (if discovered)
    if (topCandidate != null) {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("top_candidate_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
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
            Text(
              text = "CAMERA VANTAGE HYPOTHESIS",
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = OsintAmber
              )
            )
            val sharePct = ((topCandidate.confidence_share ?: 0.5) * 100).toInt()
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = StealthGreen.copy(alpha = 0.2f)
            ) {
              Text(
                text = "$sharePct% Certainty",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = FontWeight.Bold,
                  color = StealthGreen
                )
              )
            }
          }

          Text(
            text = topCandidate.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
          )

          if (topCandidate.coordinates != null) {
            Text(
              text = "Coordinates: ${topCandidate.coordinates.lat}, ${topCandidate.coordinates.lon}  •  Heading: ${topCandidate.camera_heading_deg ?: 0f}°",
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }

    // 3. Live SSE Timeline
    Text(
      text = "Live Execution Timeline",
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    )

    LazyColumn(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .testTag("sse_timeline_list"),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      items(steps.reversed()) { step ->
        TimelineItemRow(step)
      }
    }

    // 4. Cancel Button
    OutlinedButton(
      onClick = onCancelJob,
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("cancel_investigation_button"),
      colors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.error
      ),
      shape = RoundedCornerShape(10.dp)
    ) {
      Icon(imageVector = Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Cancel Analysis")
    }
  }
}

@Composable
fun TimelineItemRow(step: TimelineStep) {
  val icon: ImageVector = when (step.type) {
    StepType.INTAKE -> Icons.Default.CenterFocusStrong
    StepType.SUN_SHADOW -> Icons.Default.WbSunny
    StepType.SATELLITE_SCAN -> Icons.Default.SatelliteAlt
    StepType.OSM_GEOMETRY -> Icons.Default.AltRoute
    StepType.STREET_VIEW -> Icons.Default.Streetview
    StepType.FEATURE_MATCH -> Icons.Default.Compare
    StepType.EVIDENCE_RENDER -> Icons.Default.Image
    StepType.VERIFICATION -> Icons.Default.Verified
    StepType.SYSTEM_INFO -> Icons.Default.Info
  }

  val tintColor = when {
    !step.isCompleted -> OsintAmber
    step.type == StepType.VERIFICATION -> StealthGreen
    step.type == StepType.SUN_SHADOW -> OsintAmber
    else -> CyberCyan
  }

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(36.dp)
          .clip(CircleShape)
          .background(tintColor.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = tintColor,
          modifier = Modifier.size(20.dp)
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = step.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
          )
          val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(step.timestamp))
          Text(
            text = timeStr,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        Text(
          text = step.detail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}
