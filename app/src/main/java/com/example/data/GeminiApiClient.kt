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

class GeminiApiClient {

  companion object {
    val MODEL_CHAIN = listOf(
      "gemini-3.5-flash",
      "gemini-3.6-flash",
      "gemini-3.1-pro-preview",
      "gemini-3.8-flash"
    )
  }

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()

  /**
   * Fast, zero-dependency token count ping to validate Gemini API key across model chain.
   */
  suspend fun validateApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
    try {
      var lastErrorMsg = "Key validation failed"

      for (model in MODEL_CHAIN) {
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

        val request = Request.Builder()
          .url(url)
          .post(requestBody)
          .build()

        val response = httpClient.newCall(request).execute()
        val responseCode = response.code
        val responseBodyString = response.body?.string() ?: ""

        if (response.isSuccessful) {
          return@withContext Result.success("Key successfully verified & active ($model).")
        } else if (isHighDemandOrTransient(responseCode, responseBodyString)) {
          Log.i("GeminiApiClient", "$model transient issue ($responseCode), trying next in chain...")
          delay(500)
          continue
        } else {
          lastErrorMsg = parseErrorMessage(responseCode, responseBodyString)
          return@withContext Result.failure(Exception(lastErrorMsg))
        }
      }

      Result.failure(Exception(lastErrorMsg))
    } catch (t: Throwable) {
      Log.e("GeminiApiClient", "Key validation network error", t)
      val message = when {
        t.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
          "No internet connection. Please verify device network."
        else -> "Connection failed: ${t.localizedMessage ?: t.message ?: "Unknown network error"}"
      }
      Result.failure(Exception(message))
    }
  }

  /**
   * Sends multimodal geolocation OSINT query to Gemini with ultra-precise street/building level targeting.
   */
  suspend fun generateGeoAnalysis(
    apiKey: String,
    bitmap: Bitmap,
    additionalClues: String,
    onProgress: (String) -> Unit = {}
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      val base64Image = bitmapToBase64(bitmap)

      val systemInstructionText = """
        You are GeoSleuth Precision, an elite photographic OSINT and geolocation intelligence specialist.
        Your mission is to deduce the EXACT TRUE location worldwide (any country, region, city, or landmark) where the camera stood.

        CRITICAL INTEGRITY INSTRUCTION:
        - NEVER default to Paris, France or the Eiffel Tower unless the photo clearly and specifically depicts Paris or the Eiffel Tower.
        - Examine the photo objectively for any country worldwide: Japan, USA, Canada, Germany, Italy, Spain, Brazil, India, Australia, Egypt, Norway, China, South Korea, UK, etc.
        - If the photo was taken in a specific country, name THAT exact country, region, city, street, and landmark.
        - If the evidence in the photo is completely ambiguous or lacks distinctive landmarks, set latitude to 0.0 and longitude to 0.0, probable_country to 'Undetermined', and explain the missing evidence rather than guessing.

        Systematic OSINT protocol:
        1. Micro-Text & Typography: Transcribe visible signage, scripts (Latin, Kanji, Cyrillic, Arabic, Hangul, etc.), license plates, municipal crests, phone numbers, domain extensions.
        2. Municipal & Infrastructure Profiling: Utility poles (concrete vs wood, hole configurations, transformer shapes), road paint/delineators, guardrail standards, driving side (left vs right hand traffic).
        3. Geospatial & Topographic Triangulation: Skyline silhouettes, mountain contours, vegetation species, solar shadows, architectural era.
        4. Precision Output: Provide pinpoint coordinates with 6 decimal places. Give the exact street name or intersection address and nearest identifiable landmark.

        Always output strictly valid JSON conforming to the schema. No code fences.
      """.trimIndent()

      val prompt = buildString {
        append("Analyze this photo for pinpoint micro-targeted geolocation intelligence down to the exact street/building level.\n")
        if (additionalClues.isNotBlank()) {
          append("Additional Telemetry / Clues:\n$additionalClues\n")
        }
        append("Output strictly valid JSON with this exact schema:\n")
        append("""
          {
            "probable_country": "string",
            "probable_region": "string",
            "exact_street_address": "string (specific street, intersection, or block)",
            "nearest_landmark": "string (specific building, plaza, or identifiable feature)",
            "latitude": 0.000000,
            "longitude": 0.000000,
            "error_radius": "string (e.g. ± 15 m)",
            "confidence": "High | Medium | Low | Speculative",
            "clues": {
              "solar_and_shadows": "string",
              "environment_and_landscape": "string",
              "infrastructure_and_markers": "string",
              "cultural_and_architecture": "string"
            },
            "deduction_steps": ["string"]
          }
        """.trimIndent())
      }

      val requestPayload = JSONObject().apply {
        // System instruction
        put("systemInstruction", JSONObject().apply {
          put("parts", JSONArray().apply {
            put(JSONObject().put("text", systemInstructionText))
          })
        })

        // Contents
        val contentsArray = JSONArray().apply {
          val contentItem = JSONObject().apply {
            val partsArray = JSONArray().apply {
              // Image Part
              put(JSONObject().apply {
                put("inlineData", JSONObject().apply {
                  put("mimeType", "image/jpeg")
                  put("data", base64Image)
                })
              })
              // Text Part
              put(JSONObject().apply {
                put("text", prompt)
              })
            }
            put("parts", partsArray)
          }
          put(contentItem)
        }
        put("contents", contentsArray)

        // Generation Config: Low temperature for strict factual accuracy
        put("generationConfig", JSONObject().apply {
          put("responseMimeType", "application/json")
          put("temperature", 0.1)
        })
      }

      var lastErrorMsg = "Generation failed"

      for ((index, model) in MODEL_CHAIN.withIndex()) {
        val displayModelName = if (model == "gemini-3.8-flash") "Gemini 3.8 Flash" else model
        onProgress("Triangulating with $displayModelName...")

        // Attempt up to 2 tries per model
        for (attempt in 1..2) {
          val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
          val request = Request.Builder()
            .url(url)
            .post(requestPayload.toString().toRequestBody(jsonMediaType))
            .build()

          val response = httpClient.newCall(request).execute()
          val responseCode = response.code
          val responseBodyString = response.body?.string() ?: ""

          if (response.isSuccessful) {
            val jsonRoot = JSONObject(responseBodyString)
            val candidates = jsonRoot.optJSONArray("candidates")
            val candidate = candidates?.optJSONObject(0)
            val content = candidate?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = parts?.optJSONObject(0)?.optString("text")

            if (!text.isNullOrBlank()) {
              return@withContext Result.success(text)
            } else {
              return@withContext Result.failure(Exception("Model returned empty analysis payload."))
            }
          } else if (isHighDemandOrTransient(responseCode, responseBodyString)) {
            Log.w("GeminiApiClient", "$model high demand (attempt $attempt/2, code $responseCode)")
            if (attempt == 1) {
              onProgress("$displayModelName under high load, retrying in 1s...")
              delay(1200)
              continue
            } else if (index < MODEL_CHAIN.lastIndex) {
              val nextModel = MODEL_CHAIN[index + 1]
              onProgress("$displayModelName high demand, rerouting to $nextModel...")
              delay(800)
              break // Move to next model in MODEL_CHAIN
            } else {
              lastErrorMsg = "All Gemini endpoints experiencing high demand right now. Please wait a moment and tap 'Retry Analysis'."
            }
          } else {
            lastErrorMsg = parseErrorMessage(responseCode, responseBodyString)
            return@withContext Result.failure(Exception(lastErrorMsg))
          }
        }
      }

      Result.failure(Exception(lastErrorMsg))
    } catch (t: Throwable) {
      Log.e("GeminiApiClient", "Generation failed", t)
      Result.failure(Exception(t.localizedMessage ?: t.message ?: "Unknown network failure"))
    }
  }

  private fun isHighDemandOrTransient(code: Int, body: String): Boolean {
    if (code in listOf(404, 429, 500, 502, 503, 504)) return true
    val lower = body.lowercase()
    return lower.contains("high demand") ||
      lower.contains("overloaded") ||
      lower.contains("unavailable") ||
      lower.contains("resource_exhausted") ||
      lower.contains("try again later")
  }

  private fun parseErrorMessage(statusCode: Int, body: String): String {
    return try {
      val json = JSONObject(body)
      val errorObj = json.optJSONObject("error")
      val serverMessage = errorObj?.optString("message")

      when {
        statusCode == 400 && serverMessage?.contains("API_KEY_INVALID", ignoreCase = true) == true ->
          "Invalid API Key. Please verify key from Google AI Studio."
        statusCode == 400 && serverMessage?.contains("API key not valid", ignoreCase = true) == true ->
          "Invalid API Key. Check for missing or extra characters."
        statusCode == 403 ->
          "Access denied for this key. Ensure Gemini API is enabled in your Google Cloud/AI Studio project."
        serverMessage?.contains("high demand", ignoreCase = true) == true ||
        serverMessage?.contains("overloaded", ignoreCase = true) == true ||
        statusCode == 503 ->
          "The model is experiencing high demand. Automatic failover was attempted. Please tap 'Retry Analysis' in a few seconds."
        statusCode == 429 ->
          "Rate limit reached (HTTP 429). Please wait a few seconds before retrying."
        !serverMessage.isNullOrBlank() ->
          serverMessage
        else ->
          "HTTP error $statusCode: $body"
      }
    } catch (_: Exception) {
      "HTTP error $statusCode: $body"
    }
  }

  private fun bitmapToBase64(bitmap: Bitmap): String {
    val outputStream = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, outputStream)
    return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
  }
}
