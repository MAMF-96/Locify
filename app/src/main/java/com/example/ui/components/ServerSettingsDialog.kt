package com.example.ui.components

import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AiProvider
import com.example.data.AuthAndKeyManager
import com.example.data.ServerConfigManager
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.StealthGreen
import com.example.ui.theme.AlertRed
import com.example.ui.theme.OsintAmber
import com.example.viewmodel.ServerHealthState
import kotlinx.coroutines.launch

@Composable
fun ServerSettingsDialog(
  currentUrl: String,
  useBuiltinEngine: Boolean,
  serverHealth: ServerHealthState,
  authAndKeyManager: AuthAndKeyManager,
  onDismiss: () -> Unit,
  onToggleBuiltinMode: (Boolean) -> Unit,
  onSaveUrl: (String) -> Unit,
  onTestHealth: () -> Unit
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  var urlInput by remember { mutableStateOf(currentUrl) }
  var isBuiltinSelected by remember { mutableStateOf(useBuiltinEngine) }

  val selectedProvider by authAndKeyManager.selectedProvider.collectAsState()
  val savedKey by authAndKeyManager.savedApiKey.collectAsState()
  val customEndpoint by authAndKeyManager.customEndpoint.collectAsState()
  val customModel by authAndKeyManager.customModel.collectAsState()

  val hasEffectiveKey = authAndKeyManager.hasValidKey(selectedProvider)

  var customKeyInput by remember { mutableStateOf(savedKey ?: "") }
  var customEndpointInput by remember { mutableStateOf(customEndpoint) }
  var customModelInput by remember { mutableStateOf(customModel) }
  var keySavedNotice by remember { mutableStateOf<String?>(null) }
  var isKeyVisible by remember { mutableStateOf(false) }

  // Update input text if provider changes
  LaunchedEffect(selectedProvider, savedKey) {
    customKeyInput = savedKey ?: ""
    keySavedNotice = null
  }

  val scrollState = rememberScrollState()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Dns,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary
        )
        Text(text = "Engine & Multi-AI Settings", style = MaterialTheme.typography.titleMedium)
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // --- SECTION 1: Engine Execution Mode ---
        Text(
          text = "1. Execution Mode",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface
        )

        // Mode 1: Built-in Geo-Sleuth Engine
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (isBuiltinSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          border = if (isBuiltinSelected) CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(CyberCyan)) else null,
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              isBuiltinSelected = true
              onToggleBuiltinMode(true)
            }
            .testTag("mode_builtin_option")
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            RadioButton(
              selected = isBuiltinSelected,
              onClick = {
                isBuiltinSelected = true
                onToggleBuiltinMode(true)
              }
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Text(
                  text = "Built-in Geo-Sleuth Engine",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = StealthGreen.copy(alpha = 0.2f)
                ) {
                  Text(
                    text = "ACTIVE",
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = StealthGreen)
                  )
                }
              }
              Text(
                text = "Runs on-device with zero-latency solar calculations, shadow trigonometry, satellite/street radar, and live map evidence rendering.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }

        // Mode 2: Remote FastAPI Server
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (!isBuiltinSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          border = if (!isBuiltinSelected) CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(CyberCyan)) else null,
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              isBuiltinSelected = false
              onToggleBuiltinMode(false)
            }
            .testTag("mode_remote_option")
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            RadioButton(
              selected = !isBuiltinSelected,
              onClick = {
                isBuiltinSelected = false
                onToggleBuiltinMode(false)
              }
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "Remote FastAPI Backend",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "Connects to a deployed Docker / Cloud Run instance (see README.md).",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }

        // Remote Server Details (Visible when Remote Mode is chosen)
        if (!isBuiltinSelected) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = urlInput,
              onValueChange = { urlInput = it },
              label = { Text("Remote Server URL") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("backend_url_input"),
              textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              AssistChip(
                onClick = { urlInput = ServerConfigManager.DEFAULT_URL },
                label = { Text("10.0.2.2:8000") }
              )
              AssistChip(
                onClick = { urlInput = "http://localhost:8000" },
                label = { Text("localhost:8000") }
              )
            }

            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              shape = RoundedCornerShape(8.dp)
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(
                    imageVector = if (serverHealth.isConnected) Icons.Default.CheckCircle else Icons.Default.Error,
                    contentDescription = null,
                    tint = if (serverHealth.isConnected) StealthGreen else AlertRed,
                    modifier = Modifier.size(16.dp)
                  )
                  Text(
                    text = serverHealth.statusText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                  )
                }

                Button(
                  onClick = {
                    onSaveUrl(urlInput)
                    onTestHealth()
                  },
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_health_button"),
                  colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                  )
                ) {
                  Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Ping Server & Test Health", fontSize = 12.sp)
                }
              }
            }
          }
        }

        Divider(modifier = Modifier.padding(vertical = 4.dp))

        // --- SECTION 2: Multi-AI Model Selection (Gemini, ChatGPT, Claude, DeepSeek, Custom) ---
        Text(
          text = "2. AI Geolocation Model & Supplier",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface
        )

        Text(
          text = "Select from major AI model suppliers or connect custom OpenAI-compatible endpoints for future models.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Provider Selector Chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            val row1 = listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.ANTHROPIC)
            row1.forEach { provider ->
              val isSelected = provider == selectedProvider
              FilterChip(
                selected = isSelected,
                onClick = { authAndKeyManager.setProvider(provider) },
                label = {
                  Text(
                    text = when (provider) {
                      AiProvider.GEMINI -> "Gemini"
                      AiProvider.OPENAI -> "ChatGPT"
                      AiProvider.ANTHROPIC -> "Claude"
                      else -> provider.displayName
                    },
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                  )
                },
                modifier = Modifier.weight(1f)
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            val row2 = listOf(AiProvider.DEEPSEEK, AiProvider.CUSTOM_COMPATIBLE)
            row2.forEach { provider ->
              val isSelected = provider == selectedProvider
              FilterChip(
                selected = isSelected,
                onClick = { authAndKeyManager.setProvider(provider) },
                label = {
                  Text(
                    text = when (provider) {
                      AiProvider.DEEPSEEK -> "DeepSeek"
                      AiProvider.CUSTOM_COMPATIBLE -> "Custom / Future API"
                      else -> provider.displayName
                    },
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                  )
                },
                modifier = Modifier.weight(1f)
              )
            }
          }
        }

        // Custom endpoint fields for future supplier support
        if (selectedProvider == AiProvider.CUSTOM_COMPATIBLE) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = customEndpointInput,
              onValueChange = {
                customEndpointInput = it
                authAndKeyManager.setCustomEndpoint(it)
              },
              label = { Text("Custom API Endpoint URL") },
              placeholder = { Text("https://api.together.xyz/v1/chat/completions") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
              textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            )

            OutlinedTextField(
              value = customModelInput,
              onValueChange = {
                customModelInput = it
                authAndKeyManager.setCustomModel(it)
              },
              label = { Text("Custom Model Identifier") },
              placeholder = { Text("e.g. meta-llama/Llama-3.2-11B-Vision-Instruct") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
              textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            )
          }
        }

        // Selected Provider Status Badge
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = if (hasEffectiveKey) StealthGreen.copy(alpha = 0.12f) else OsintAmber.copy(alpha = 0.12f),
          border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(if (hasEffectiveKey) StealthGreen.copy(alpha = 0.5f) else OsintAmber.copy(alpha = 0.5f))
          )
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = if (hasEffectiveKey) Icons.Default.CheckCircle else Icons.Default.KeyOff,
              contentDescription = null,
              tint = if (hasEffectiveKey) StealthGreen else OsintAmber,
              modifier = Modifier.size(18.dp)
            )
            val modelLabel = if (selectedProvider == AiProvider.CUSTOM_COMPATIBLE) customModelInput else selectedProvider.defaultModel
            Text(
              text = if (hasEffectiveKey) "${selectedProvider.displayName}: Ready ($modelLabel)"
                     else "${selectedProvider.displayName}: No key set (limited to EXIF/hints)",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = if (hasEffectiveKey) StealthGreen else OsintAmber)
            )
          }
        }

        // Key Input for chosen provider
        OutlinedTextField(
          value = customKeyInput,
          onValueChange = {
            customKeyInput = it
            keySavedNotice = null
          },
          label = { Text("${selectedProvider.displayName} API Key") },
          placeholder = {
            Text(
              when (selectedProvider) {
                AiProvider.GEMINI -> "AIzaSy..."
                AiProvider.OPENAI -> "sk-..."
                AiProvider.ANTHROPIC -> "sk-ant-..."
                AiProvider.DEEPSEEK -> "sk-..."
                AiProvider.CUSTOM_COMPATIBLE -> "Bearer API Key (Optional for local)"
              }
            )
          },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_api_key_input"),
          visualTransformation = if (isKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { isKeyVisible = !isKeyVisible }) {
              Icon(
                imageVector = if (isKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                contentDescription = "Toggle key visibility"
              )
            }
          }
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = {
              coroutineScope.launch {
                val res = authAndKeyManager.validateAndSaveKey(
                  customKeyInput,
                  selectedProvider,
                  customEndpointInput,
                  customModelInput
                )
                keySavedNotice = if (res is com.example.data.KeyValidationResult.Success) {
                  res.message
                } else if (res is com.example.data.KeyValidationResult.Failure) {
                  res.error
                } else {
                  "Key saved."
                }
              }
            },
            modifier = Modifier.weight(1f)
          ) {
            Text("Save Key")
          }

          if (selectedProvider == AiProvider.GEMINI) {
            OutlinedButton(
              onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AuthAndKeyManager.AI_STUDIO_KEY_URL)).apply {
                  flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
              },
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Get Key", fontSize = 11.sp)
            }
          } else {
            OutlinedButton(
              onClick = {
                val url = when (selectedProvider) {
                  AiProvider.OPENAI -> "https://platform.openai.com/api-keys"
                  AiProvider.ANTHROPIC -> "https://console.anthropic.com/settings/keys"
                  AiProvider.DEEPSEEK -> "https://platform.deepseek.com/api_keys"
                  else -> "https://platform.openai.com/api-keys"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                  flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
              },
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Get Key", fontSize = 11.sp)
            }
          }
        }

        if (keySavedNotice != null) {
          Text(
            text = keySavedNotice!!,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = if (keySavedNotice!!.contains("success", ignoreCase = true) || keySavedNotice!!.contains("verified", ignoreCase = true) || keySavedNotice!!.contains("reachable", ignoreCase = true)) StealthGreen else AlertRed
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onToggleBuiltinMode(isBuiltinSelected)
          onSaveUrl(urlInput)
          onDismiss()
        },
        modifier = Modifier.testTag("save_server_button")
      ) {
        Text("Done")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}
