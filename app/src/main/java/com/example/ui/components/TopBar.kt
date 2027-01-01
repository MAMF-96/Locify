package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.StealthGreen
import com.example.ui.theme.AlertRed
import com.example.ui.theme.OsintAmber
import com.example.viewmodel.ServerHealthState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
  serverHealth: ServerHealthState,
  onOpenServerSettings: () -> Unit,
  onOpenHistory: () -> Unit
) {
  TopAppBar(
    modifier = Modifier.testTag("app_top_bar"),
    colors = TopAppBarDefaults.topAppBarColors(
      containerColor = MaterialTheme.colorScheme.surface,
      titleContentColor = MaterialTheme.colorScheme.onSurface
    ),
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(38.dp)
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Default.TravelExplore,
              contentDescription = "GeoSleuth Icon",
              tint = CyberCyan,
              modifier = Modifier.size(24.dp)
            )
          }
        }
        Column {
          Text(
            text = "GeoSleuth",
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.5.sp
            )
          )
          Text(
            text = "OSINT Geolocation Agent",
            style = MaterialTheme.typography.bodySmall.copy(
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontSize = 11.sp
            )
          )
        }
      }
    },
    actions = {
      // Backend / Engine Status Pill
      val statusColor = when {
        serverHealth.isBuiltinMode -> StealthGreen
        serverHealth.isChecking -> OsintAmber
        serverHealth.isConnected -> StealthGreen
        else -> AlertRed
      }

      val statusLabel = when {
        serverHealth.isBuiltinMode -> "Built-in Engine"
        serverHealth.isConnected -> "Remote OK"
        serverHealth.isChecking -> "Checking"
        else -> "Remote Offline"
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
          .padding(end = 4.dp)
          .clip(RoundedCornerShape(16.dp))
          .clickable { onOpenServerSettings() }
          .testTag("server_status_pill")
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .background(statusColor, CircleShape)
          )
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
          )
          Icon(
            imageVector = Icons.Default.Dns,
            contentDescription = "Server Settings",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      IconButton(
        onClick = onOpenHistory,
        modifier = Modifier.testTag("history_button")
      ) {
        Icon(
          imageVector = Icons.Default.History,
          contentDescription = "Past Investigations",
          tint = MaterialTheme.colorScheme.onSurface
        )
      }
    }
  )
}
