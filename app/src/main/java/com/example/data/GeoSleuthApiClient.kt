package com.example.data

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class GeoSleuthApiClient {

  private val okHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()

  private val sseClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.SECONDS) // Infinite read timeout for SSE stream
    .build()

  private val moshi = Moshi.Builder()
    .add(KotlinJsonAdapterFactory())
    .build()

  private val jobCreatedAdapter = moshi.adapter(JobCreatedResponse::class.java)
  private val jobStatusAdapter = moshi.adapter(JobStatusResponse::class.java)
  private val healthAdapter = moshi.adapter(HealthResponse::class.java)

  suspend fun checkHealth(baseUrl: String): Result<HealthResponse> = withContext(Dispatchers.IO) {
    try {
      val url = "${baseUrl.trimEnd('/')}/health"
      val request = Request.Builder().url(url).get().build()
      val response = okHttpClient.newCall(request).execute()
      val body = response.body?.string() ?: ""
      if (response.isSuccessful) {
        val health = healthAdapter.fromJson(body)
        if (health != null) {
          Result.success(health)
        } else {
          Result.failure(Exception("Could not parse health response"))
        }
      } else {
        Result.failure(Exception("HTTP ${response.code}: $body"))
      }
    } catch (e: Exception) {
      Log.w("GeoSleuthApiClient", "Health check failed: ${e.message}")
      Result.failure(e)
    }
  }

  suspend fun submitJob(
    baseUrl: String,
    imageBytes: ByteArray,
    fileName: String = "photo.jpg",
    hint: String = ""
  ): Result<JobCreatedResponse> = withContext(Dispatchers.IO) {
    try {
      val url = "${baseUrl.trimEnd('/')}/jobs"
      val imageBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())

      val multipartBuilder = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("photo", fileName, imageBody)

      if (hint.isNotBlank()) {
        multipartBuilder.addFormDataPart("hint", hint)
      }

      val request = Request.Builder()
        .url(url)
        .post(multipartBuilder.build())
        .build()

      val response = okHttpClient.newCall(request).execute()
      val responseText = response.body?.string() ?: ""

      if (response.isSuccessful) {
        val parsed = jobCreatedAdapter.fromJson(responseText)
        if (parsed != null) {
          Result.success(parsed)
        } else {
          Result.failure(Exception("Failed to parse created job response"))
        }
      } else {
        Result.failure(Exception("Server error HTTP ${response.code}: $responseText"))
      }
    } catch (e: Exception) {
      Log.e("GeoSleuthApiClient", "Failed to submit job: ${e.message}", e)
      Result.failure(e)
    }
  }

  suspend fun getJobStatus(baseUrl: String, jobId: String): Result<JobStatusResponse> =
    withContext(Dispatchers.IO) {
      try {
        val url = "${baseUrl.trimEnd('/')}/jobs/$jobId"
        val request = Request.Builder().url(url).get().build()
        val response = okHttpClient.newCall(request).execute()
        val body = response.body?.string() ?: ""

        if (response.isSuccessful) {
          val parsed = jobStatusAdapter.fromJson(body)
          if (parsed != null) {
            Result.success(parsed)
          } else {
            Result.failure(Exception("Empty job status body"))
          }
        } else {
          Result.failure(Exception("HTTP ${response.code}: $body"))
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun deleteJob(baseUrl: String, jobId: String): Result<Boolean> = withContext(Dispatchers.IO) {
    try {
      val url = "${baseUrl.trimEnd('/')}/jobs/$jobId"
      val request = Request.Builder().url(url).delete().build()
      val response = okHttpClient.newCall(request).execute()
      Result.success(response.isSuccessful)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  fun getFileUrl(baseUrl: String, jobId: String, fileName: String): String {
    return "${baseUrl.trimEnd('/')}/jobs/$jobId/files/$fileName"
  }

  fun streamEvents(baseUrl: String, jobId: String): Flow<TimelineStep> = callbackFlow {
    val url = "${baseUrl.trimEnd('/')}/jobs/$jobId/events"
    val request = Request.Builder().url(url).get().build()

    var response: Response? = null
    try {
      response = sseClient.newCall(request).execute()
      val body = response.body
      if (body != null) {
        val reader = BufferedReader(InputStreamReader(body.byteStream()))
        var line: String? = reader.readLine()
        var currentData = StringBuilder()

        while (line != null) {
          if (line.startsWith("data:")) {
            val jsonPart = line.substring(5).trim()
            currentData.append(jsonPart)
          } else if (line.isEmpty() && currentData.isNotEmpty()) {
            val fullJson = currentData.toString()
            currentData = StringBuilder()
            val step = parseSseToTimelineStep(fullJson)
            if (step != null) {
              trySend(step)
            }
          }
          line = reader.readLine()
        }
      }
    } catch (e: Exception) {
      Log.w("GeoSleuthApiClient", "SSE connection ended: ${e.message}")
    } finally {
      response?.close()
      close()
    }

    awaitClose {
      response?.close()
    }
  }

  private fun parseSseToTimelineStep(jsonString: String): TimelineStep? {
    return try {
      val obj = JSONObject(jsonString)
      val eventType = obj.optString("event", "message")
      val timestamp = (obj.optDouble("timestamp", System.currentTimeMillis() / 1000.0) * 1000).toLong()

      when (eventType) {
        "step_started" -> {
          val script = obj.optString("script", "tool")
          val stepType = mapScriptToStepType(script)
          TimelineStep(
            id = "step_${System.currentTimeMillis()}_${script}",
            title = "Executing ${script}",
            detail = "Starting tool-verified analysis with allowlisted OSINT script...",
            timestamp = timestamp,
            type = stepType
          )
        }
        "script_finished" -> {
          val script = obj.optString("script", "tool")
          val duration = obj.optDouble("duration", 0.0)
          val success = obj.optBoolean("success", true)
          val stepType = mapScriptToStepType(script)
          TimelineStep(
            id = "fin_${System.currentTimeMillis()}_${script}",
            title = "Completed ${script} (${duration}s)",
            detail = if (success) "Script executed cleanly and produced verified artifacts." else "Script reported warning or fallback.",
            timestamp = timestamp,
            type = stepType,
            isCompleted = success
          )
        }
        "board_summary" -> {
          val topCandidate = obj.optJSONObject("top_candidate")
          val name = topCandidate?.optString("name") ?: "Top candidate updated"
          TimelineStep(
            id = "board_${System.currentTimeMillis()}",
            title = "Candidate Board Updated",
            detail = "Leading candidate: $name",
            timestamp = timestamp,
            type = StepType.FEATURE_MATCH
          )
        }
        "message" -> {
          val msg = obj.optString("message", "Processing...")
          TimelineStep(
            id = "msg_${System.currentTimeMillis()}",
            title = "Analysis Progress",
            detail = msg,
            timestamp = timestamp,
            type = StepType.SYSTEM_INFO
          )
        }
        "done" -> {
          TimelineStep(
            id = "done_${System.currentTimeMillis()}",
            title = "Investigation Completed",
            detail = "Final coordinates, error radius, and reasoning claims verified.",
            timestamp = timestamp,
            type = StepType.VERIFICATION
          )
        }
        "error" -> {
          val err = obj.optString("error", "Error encountered")
          TimelineStep(
            id = "err_${System.currentTimeMillis()}",
            title = "Execution Alert",
            detail = err,
            timestamp = timestamp,
            type = StepType.SYSTEM_INFO,
            isCompleted = false
          )
        }
        else -> null
      }
    } catch (e: Exception) {
      null
    }
  }

  private fun mapScriptToStepType(script: String): StepType {
    val lower = script.lowercase()
    return when {
      lower.contains("intake") || lower.contains("exif") || lower.contains("ocr") -> StepType.INTAKE
      lower.contains("sun") -> StepType.SUN_SHADOW
      lower.contains("sat_scan") -> StepType.SATELLITE_SCAN
      lower.contains("osm") || lower.contains("overpass") || lower.contains("corridor") -> StepType.OSM_GEOMETRY
      lower.contains("streetview") -> StepType.STREET_VIEW
      lower.contains("match") || lower.contains("skyline") || lower.contains("dem") -> StepType.FEATURE_MATCH
      lower.contains("render_evidence") -> StepType.EVIDENCE_RENDER
      lower.contains("verify") -> StepType.VERIFICATION
      else -> StepType.SYSTEM_INFO
    }
  }
}
