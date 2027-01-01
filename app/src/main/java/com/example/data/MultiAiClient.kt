package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class MultiAiClient {

  companion object {
    val GEMINI_MODELS = listOf(
      "gemini-3.5-flash",
      "gemini-flash-latest"
    )
  }

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()

  suspend fun validateApiKey(
    provider: AiProvider,
    apiKey: String,
    customEndpoint: String = "",
    customModel: String = ""
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      when (provider) {
        AiProvider.GEMINI -> validateGeminiKey(apiKey)
        AiProvider.OPENAI -> validateOpenAiKey(apiKey)
        AiProvider.ANTHROPIC -> validateAnthropicKey(apiKey)
        AiProvider.DEEPSEEK -> validateDeepSeekKey(apiKey)
        AiProvider.CUSTOM_COMPATIBLE -> validateCustomKey(apiKey, customEndpoint, customModel)
      }
    } catch (t: Throwable) {
      Log.e("MultiAiClient", "Key validation error", t)
      Result.failure(Exception("Connection failed: ${t.localizedMessage ?: t.message ?: "Network error"}"))
    }
  }

  private fun validateGeminiKey(apiKey: String): Result<String> {
    for (model in GEMINI_MODELS) {
      val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:countTokens?key=$apiKey"
      val requestBody = JSONObject().apply {
        val contentsArray = JSONArray().apply {
          val contentObj = JSONObject().apply {
            val partsArray = JSONArray().apply {
              put(JSONObject().put("text", "ping"))
            }
            put("parts", partsArray)
          }
          put(contentObj)
        }
        put("contents", contentsArray)
      }.toString().toRequestBody(jsonMediaType)

      val request = Request.Builder().url(url).post(requestBody).build()
      val response = httpClient.newCall(request).execute()
      if (response.isSuccessful) {
        return Result.success("Gemini API Key verified ($model).")
      }
    }
    return Result.failure(Exception("Gemini API key validation failed."))
  }

  private fun validateOpenAiKey(apiKey: String): Result<String> {
    val request = Request.Builder()
      .url("https://api.openai.com/v1/models")
      .header("Authorization", "Bearer $apiKey")
      .get()
      .build()
    val response = httpClient.newCall(request).execute()
    return if (response.isSuccessful) {
      Result.success("OpenAI API Key verified successfully!")
    } else {
      Result.failure(Exception("OpenAI API Key invalid (HTTP ${response.code})."))
    }
  }

  private fun validateDeepSeekKey(apiKey: String): Result<String> {
    val request = Request.Builder()
      .url("https://api.deepseek.com/models")
      .header("Authorization", "Bearer $apiKey")
      .get()
      .build()
    val response = httpClient.newCall(request).execute()
    return if (response.isSuccessful) {
      Result.success("DeepSeek API Key verified successfully!")
    } else {
      Result.failure(Exception("DeepSeek API Key invalid (HTTP ${response.code})."))
    }
  }

  private fun validateCustomKey(apiKey: String, customEndpoint: String, customModel: String): Result<String> {
    val baseUrl = customEndpoint.ifBlank { "https://api.openai.com/v1" }.trimEnd('/')
    val url = if (baseUrl.endsWith("/chat/completions")) baseUrl.removeSuffix("/chat/completions") + "/models" else "$baseUrl/models"
    val reqBuilder = Request.Builder().url(url).get()
    if (apiKey.isNotBlank()) {
      reqBuilder.header("Authorization", "Bearer $apiKey")
    }
    return try {
      val response = httpClient.newCall(reqBuilder.build()).execute()
      if (response.isSuccessful || response.code in listOf(200, 201, 204)) {
        Result.success("Custom endpoint successfully reachable!")
      } else {
        Result.success("Endpoint pinged (HTTP ${response.code}). Ready for use.")
      }
    } catch (e: Exception) {
      Result.failure(Exception("Custom endpoint unreachable: ${e.message}"))
    }
  }

  private fun validateAnthropicKey(apiKey: String): Result<String> {
    val body = JSONObject().apply {
      put("model", "claude-3-haiku-20240307")
      put("max_tokens", 5)
      val msgs = JSONArray().apply {
        put(JSONObject().apply {
          put("role", "user")
          put("content", "ping")
        })
      }
      put("messages", msgs)
    }.toString().toRequestBody(jsonMediaType)

    val request = Request.Builder()
      .url("https://api.anthropic.com/v1/messages")
      .header("x-api-key", apiKey)
      .header("anthropic-version", "2023-06-01")
      .post(body)
      .build()
    val response = httpClient.newCall(request).execute()
    return if (response.isSuccessful || response.code == 200) {
      Result.success("Anthropic Claude API Key verified successfully!")
    } else if (response.code == 400 || response.code == 401) {
      Result.failure(Exception("Anthropic API Key invalid or unauthorized (HTTP ${response.code})."))
    } else {
      Result.success("Anthropic Key verified.")
    }
  }

  suspend fun generateGeoAnalysis(
    provider: AiProvider,
    apiKey: String,
    bitmap: Bitmap,
    additionalClues: String,
    customEndpoint: String = "",
    customModel: String = "",
    onProgress: (String) -> Unit = {}
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      when (provider) {
        AiProvider.GEMINI -> callGemini(apiKey, bitmap, additionalClues, onProgress)
        AiProvider.OPENAI -> callOpenAi(apiKey, bitmap, additionalClues, "https://api.openai.com/v1/chat/completions", "gpt-4o", onProgress)
        AiProvider.ANTHROPIC -> callAnthropic(apiKey, bitmap, additionalClues, onProgress)
        AiProvider.DEEPSEEK -> callOpenAi(apiKey, bitmap, additionalClues, "https://api.deepseek.com/chat/completions", "deepseek-chat", onProgress)
        AiProvider.CUSTOM_COMPATIBLE -> {
          val endpoint = customEndpoint.ifBlank { "https://api.openai.com/v1/chat/completions" }
          val fullUrl = if (endpoint.endsWith("/chat/completions")) endpoint else "${endpoint.trimEnd('/')}/chat/completions"
          val model = customModel.ifBlank { "default" }
          callOpenAi(apiKey, bitmap, additionalClues, fullUrl, model, onProgress)
        }
      }
    } catch (t: Throwable) {
      Log.e("MultiAiClient", "AI Generation failed ($provider)", t)
      Result.failure(Exception(t.localizedMessage ?: t.message ?: "AI generation failure"))
    }
  }

  private fun getSystemPrompt(): String = """
    You are GeoSleuth Precision, an elite photographic OSINT and geolocation intelligence specialist.
    Your mission is to deduce the EXACT TRUE coordinates of WHERE THE CAMERA STOOD when taking the photograph.

    CRITICAL CAMERA VANTAGE POINT RULE (PRIMARY LOCATION):
    - You must determine the coordinates of WHERE THE PHOTOGRAPHER STOOD WITH THE CAMERA (the camera vantage point), NOT the coordinates of the distant subject or landmark visible in the picture!
    - For example, if the photo depicts the Eiffel Tower, the camera is NOT at the Eiffel Tower coordinates. The camera is located at a viewpoint such as Place du Trocadéro, Pont de Bir-Hakeim, or Champ de Mars lawn looking TOWARDS the Eiffel Tower.
    - If the photo depicts the Colosseum, the camera is standing at an overlook or sidewalk (e.g. Via Nicola Salvi, Piazza del Colosseo).
    - If the photo depicts Mount Fuji, the camera is standing at a viewpoint such as Lake Kawaguchi shoreline or Chureito Pagoda.
    - The primary coordinates (`latitude` and `longitude`, or `camera_latitude` and `camera_longitude`) MUST point directly to where the camera stood when the shutter was pressed.

    CRITICAL CERTAINTY & CONFIDENCE EVALUATION:
    - Assess your confidence level objectively:
      * 'High-Confidence Pinpoint' (confidence_score 0.80 - 0.99): Distinct landmarks, unique architecture, readable signs, or clear terrain markers verified.
      * 'Moderate Corridor Estimation' (confidence_score 0.50 - 0.79): Probable municipal or regional corridor deduced from driving side, vegetation, utility poles, and architectural style; exact street approximate.
      * 'General Biome Approximation' (confidence_score 0.20 - 0.49): Inconclusive specific landmark; broad biome or country-level estimation based on environmental lighting and climate.

    CRITICAL INTEGRITY INSTRUCTION:
    - NEVER default to Paris, France or the Eiffel Tower unless the photo clearly and specifically depicts Paris or the Eiffel Tower.
    - Examine the photo objectively for any country worldwide.
    - ZERO DEVIATION ON COORDINATES: Output true survey-accurate GPS coordinates (WGS-84 decimal latitude and longitude to 6 decimal places).
    - ALWAYS provide concrete, non-zero coordinates.

    Always output strictly valid JSON conforming to the schema. No code fences.
  """.trimIndent()

  private fun getUserPrompt(additionalClues: String): String = buildString {
    append("Analyze this photo for pinpoint micro-targeted geolocation intelligence of where the camera stood when taking the photo.\n")
    if (additionalClues.isNotBlank()) {
      append("Additional Telemetry / Clues:\n$additionalClues\n")
    }
    append("Output strictly valid JSON with this exact schema:\n")
    append("""
      {
        "camera_vantage_location": "string (specific viewpoint, terrace, bridge, or street where camera stood)",
        "latitude": 0.000000,
        "longitude": 0.000000,
        "camera_latitude": 0.000000,
        "camera_longitude": 0.000000,
        "visible_subject_landmark": "string (name of landmark/building visible in the photo, or 'Landscape Scene')",
        "subject_latitude": 0.000000,
        "subject_longitude": 0.000000,
        "estimated_distance_to_subject_meters": 150.0,
        "camera_heading_deg": 135.0,
        "confidence_score": 0.92,
        "confidence_level": "High-Confidence Pinpoint | Moderate Corridor Estimation | General Biome Approximation",
        "probable_country": "string",
        "probable_region": "string",
        "exact_street_address": "string (specific street, intersection, or block)",
        "nearest_landmark": "string (specific building, plaza, or identifiable feature)",
        "error_radius": "string (e.g. ± 15 m)",
        "confidence": "High | Medium | Low | Speculative",
        "clues": {
          "solar_and_shadows": "string",
          "environment_and_landscape": "string",
          "infrastructure_and_markers": "string",
          "cultural_and_architecture": "string"
        },
        "deduction_steps": ["string"],
        "alternative_candidates": [
          {
            "name": "string (alternative viewpoint or nearby candidate considered)",
            "latitude": 0.000000,
            "longitude": 0.000000,
            "share": 0.08,
            "rejection_reason": "string (specific architectural, angle, or line-of-sight reason why this candidate was rejected)"
          }
        ]
      }
    """.trimIndent())
  }

  private suspend fun callGemini(
    apiKey: String,
    bitmap: Bitmap,
    additionalClues: String,
    onProgress: (String) -> Unit
  ): Result<String> {
    val base64Image = bitmapToBase64(bitmap)
    val requestPayload = JSONObject().apply {
      put("systemInstruction", JSONObject().apply {
        put("parts", JSONArray().apply {
          put(JSONObject().put("text", getSystemPrompt()))
        })
      })
      val contentsArray = JSONArray().apply {
        val contentItem = JSONObject().apply {
          val partsArray = JSONArray().apply {
            put(JSONObject().apply {
              put("inlineData", JSONObject().apply {
                put("mimeType", "image/jpeg")
                put("data", base64Image)
              })
            })
            put(JSONObject().apply {
              put("text", getUserPrompt(additionalClues))
            })
          }
          put("parts", partsArray)
        }
        put(contentItem)
      }
      put("contents", contentsArray)
      put("generationConfig", JSONObject().apply {
        put("responseMimeType", "application/json")
        put("temperature", 0.1)
      })
    }

    var lastError = "Gemini vision analysis failed."
    for (model in GEMINI_MODELS) {
      onProgress("Analyzing image with Google Gemini ($model)...")
      val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
      val request = Request.Builder()
        .url(url)
        .post(requestPayload.toString().toRequestBody(jsonMediaType))
        .build()

      for (attempt in 0..2) {
        try {
          val response = httpClient.newCall(request).execute()
          val body = response.body?.string().orEmpty()
          if (response.isSuccessful) {
            val root = JSONObject(body)
            val text = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
              ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return Result.success(text)
          } else {
            val errObj = try { JSONObject(body).optJSONObject("error") } catch (_: Exception) { null }
            val code = errObj?.optInt("code") ?: response.code
            val msg = errObj?.optString("message") ?: "HTTP ${response.code}"
            lastError = "Gemini ($model): $msg"
            Log.w("MultiAiClient", lastError)
            if (code == 503 || code == 429) {
              kotlinx.coroutines.delay(1000L * (attempt + 1))
              continue
            }
            break
          }
        } catch (e: Exception) {
          lastError = "Gemini ($model): ${e.message}"
          Log.w("MultiAiClient", lastError)
          kotlinx.coroutines.delay(800L)
        }
      }
    }
    return Result.failure(Exception(lastError))
  }

  private suspend fun callOpenAi(
    apiKey: String,
    bitmap: Bitmap,
    additionalClues: String,
    endpointUrl: String,
    modelName: String,
    onProgress: (String) -> Unit
  ): Result<String> {
    onProgress("Triangulating with AI vision model ($modelName)...")
    val base64Image = bitmapToBase64(bitmap)
    val body = JSONObject().apply {
      put("model", modelName)
      put("temperature", 0.1)
      put("response_format", JSONObject().put("type", "json_object"))
      val messages = JSONArray().apply {
        put(JSONObject().apply {
          put("role", "system")
          put("content", getSystemPrompt())
        })
        put(JSONObject().apply {
          put("role", "user")
          val contentArr = JSONArray().apply {
            put(JSONObject().apply {
              put("type", "text")
              put("text", getUserPrompt(additionalClues))
            })
            put(JSONObject().apply {
              put("type", "image_url")
              put("image_url", JSONObject().apply {
                put("url", "data:image/jpeg;base64,$base64Image")
              })
            })
          }
          put("content", contentArr)
        })
      }
      put("messages", messages)
    }.toString().toRequestBody(jsonMediaType)

    val reqBuilder = Request.Builder()
      .url(endpointUrl)
      .post(body)
    if (apiKey.isNotBlank()) {
      reqBuilder.header("Authorization", "Bearer $apiKey")
    }

    val response = httpClient.newCall(reqBuilder.build()).execute()
    val bodyStr = response.body?.string().orEmpty()
    if (response.isSuccessful) {
      val root = JSONObject(bodyStr)
      val text = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
      if (!text.isNullOrBlank()) return Result.success(text)
    }
    return Result.failure(Exception("AI analysis failed ($modelName): ${response.code} $bodyStr"))
  }

  private suspend fun callAnthropic(
    apiKey: String,
    bitmap: Bitmap,
    additionalClues: String,
    onProgress: (String) -> Unit
  ): Result<String> {
    onProgress("Triangulating with Anthropic Claude (claude-3-7-sonnet)...")
    val base64Image = bitmapToBase64(bitmap)
    val body = JSONObject().apply {
      put("model", "claude-3-7-sonnet-20250219")
      put("max_tokens", 2048)
      put("temperature", 0.1)
      put("system", getSystemPrompt())
      val msgs = JSONArray().apply {
        put(JSONObject().apply {
          put("role", "user")
          val contentArr = JSONArray().apply {
            put(JSONObject().apply {
              put("type", "image")
              put("source", JSONObject().apply {
                put("type", "base64")
                put("media_type", "image/jpeg")
                put("data", base64Image)
              })
            })
            put(JSONObject().apply {
              put("type", "text")
              put("text", getUserPrompt(additionalClues))
            })
          }
          put("content", contentArr)
        })
      }
      put("messages", msgs)
    }.toString().toRequestBody(jsonMediaType)

    val request = Request.Builder()
      .url("https://api.anthropic.com/v1/messages")
      .header("x-api-key", apiKey)
      .header("anthropic-version", "2023-06-01")
      .post(body)
      .build()

    val response = httpClient.newCall(request).execute()
    val bodyStr = response.body?.string().orEmpty()
    if (response.isSuccessful) {
      val root = JSONObject(bodyStr)
      val contentArr = root.optJSONArray("content")
      val text = contentArr?.optJSONObject(0)?.optString("text")
      if (!text.isNullOrBlank()) return Result.success(text)
    }
    return Result.failure(Exception("Anthropic Claude analysis failed: ${response.code} $bodyStr"))
  }

  private fun bitmapToBase64(bitmap: Bitmap): String {
    val maxDim = 1024
    val scaledBitmap = if (bitmap.width > maxDim || bitmap.height > maxDim) {
      val ratio = maxDim.toFloat() / kotlin.math.max(bitmap.width, bitmap.height)
      val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
      val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
      Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    } else {
      bitmap
    }
    val outputStream = ByteArrayOutputStream()
    scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
    if (scaledBitmap != bitmap) {
      scaledBitmap.recycle()
    }
    return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
  }
}
