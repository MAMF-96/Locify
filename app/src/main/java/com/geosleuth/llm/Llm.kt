package com.geosleuth.llm

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class Provider(val label: String, val keyPage: String, val defaultModel: String) {
  ANTHROPIC("Anthropic Claude", "https://platform.claude.com/settings/keys", "claude-opus-5-6"),
  GEMINI("Google Gemini", "https://aistudio.google.com/apikey", "gemini-4-hydrogen"),
  OPENAI("OpenAI", "https://platform.openai.com/api-keys", "gpt-6.2-sol"),
  CUSTOM("OpenAI-compatible server", "", ""),
}

data class LlmConfig(val provider: Provider, val key: String, val model: String, val endpoint: String = "")

/** A tool in JSON Schema form, which every provider accepts. */
class ToolSpec(val name: String, val description: String, val schema: JSONObject)

class ToolCall(val id: String, val name: String, val args: JSONObject)

class ToolOutput(val text: String, val jpeg: ByteArray? = null, val isError: Boolean = false)

/** [cutOff]: the answer hit the output limit, so its tool calls may be incomplete and must not run. */
class Reply(val text: String, val calls: List<ToolCall>, val cutOff: Boolean, val tokens: Long)

/** [message] is shown to the user as it is. */
class LlmException(message: String, val code: Int? = null, val dayUsedUp: Boolean = false) : Exception(message)

/**
 * One conversation. The history stays in the provider's own format and only ever grows: providers sign their
 * reasoning blocks and reject a conversation whose earlier part was changed.
 */
abstract class Llm(protected val config: LlmConfig, protected val system: String, protected val tools: List<ToolSpec>) {
  protected val history = JSONArray()

  /** Told why and how long a request waits, so that a pause does not look like a hang. */
  var onWait: (String) -> Unit = {}

  abstract fun addUser(text: String, jpeg: ByteArray? = null)

  /** One output per call of the last reply, in the same order. */
  abstract fun addResults(results: List<Pair<ToolCall, ToolOutput>>)

  /** Asks for the next reply and records it in the history. */
  abstract suspend fun next(): Reply

  protected abstract val baseUrl: String
  private var testUrl: String? = null

  protected abstract fun Request.Builder.auth(): Request.Builder

  /** Model ids the key can use. Doubles as the key check: a rejected key throws. */
  open suspend fun models(): List<String> {
    val data = get("models").getJSONArray("data")
    return data.objects().map { it.getString("id") }
  }

  protected suspend fun post(path: String, body: JSONObject, retryQuota: Boolean = true) =
    request(build(path) { post(body.toString().toRequestBody(JSON)) }, retryQuota)

  protected suspend fun get(path: String) = request(build(path) { })

  private fun build(path: String, change: Request.Builder.() -> Unit) = try {
    Request.Builder().url("${testUrl ?: baseUrl}/$path").apply(change).auth().build()
  } catch (_: IllegalArgumentException) {
    throw LlmException("The server address or the API key contains characters that are not allowed.")
  }

  private suspend fun request(request: Request, retryQuota: Boolean = true): JSONObject {
    var attempt = 0
    while (true) {
      val failure = try {
        client.newCall(request).await().use { r ->
          val text = r.body?.string().orEmpty()
          if (r.isSuccessful) {
            return try {
              JSONObject(text)
            } catch (_: JSONException) {
              throw LlmException("${config.provider.label} sent a reply that is not JSON. Check the server address.")
            }
          }
          val message = errorMessage(text).ifEmpty { "no details" }
          val wait = r.header("retry-after")?.toLongOrNull()
          if (r.code == 429 && ("per day" in message || wait != null && wait > MAX_WAIT)) {
            throw LlmException("The limit of your ${config.provider.label} key for this model is used up. Choose another model in Settings, or wait. $message", 429, dayUsedUp = true)
          }
          when (r.code) {
            401, 403 -> throw LlmException("${config.provider.label} rejected the API key (${r.code}): $message")
            408, 429, in 500..599 -> Failure("${config.provider.label} is not answering (${r.code}): $message",
              wait, r.code)
            else -> throw LlmException("${config.provider.label} error ${r.code}: $message", r.code)
          }
        }
      } catch (e: IOException) {
        Failure("Connection to ${config.provider.label} failed: ${e.message}", null, null)
      }
      if (++attempt >= ATTEMPTS || failure.code == 429 && !retryQuota) throw LlmException(failure.message, failure.code)
      val pause = (failure.retryAfter?.times(1000) ?: (retryDelay shl attempt)).coerceAtMost(MAX_WAIT * 1000)
      onWait("${failure.message.take(160)} Trying again in ${pause / 1000} s.")
      delay(pause)
    }
  }

  private class Failure(val message: String, val retryAfter: Long?, val code: Int?)

  private fun errorMessage(body: String): String = try {
    when (val error = JSONObject(body).opt("error")) {
      is JSONObject -> error.optString("message")
      else -> error?.toString().orEmpty()
    }
  } catch (_: JSONException) {
    ""
  }.take(400)

  companion object {
    private const val MAX_WAIT = 120L // seconds
    private const val ATTEMPTS = 6 // the waits add up to 62 s, longer than a per-minute limit
    private val JSON = "application/json".toMediaType()
    internal var retryDelay = 1000L

    // A reasoning model can stay silent for minutes before its first byte
    private val client = OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .writeTimeout(2, TimeUnit.MINUTES)
      .readTimeout(10, TimeUnit.MINUTES)
      .callTimeout(12, TimeUnit.MINUTES)
      .followRedirects(false) // a redirect would resend the key and the photo somewhere else
      .build()

    fun create(config: LlmConfig, system: String, tools: List<ToolSpec>, testUrl: String? = null): Llm = when (config.provider) {
      Provider.ANTHROPIC -> Anthropic(config, system, tools)
      Provider.GEMINI -> Gemini(config, system, tools)
      Provider.OPENAI -> OpenAi(config, system, tools)
      Provider.CUSTOM -> ChatCompletions(config, system, tools)
    }.also { it.testUrl = testUrl }
  }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { c ->
  c.invokeOnCancellation { cancel() }
  enqueue(object : Callback {
    override fun onFailure(call: Call, e: IOException) = c.resumeWithException(e)
    override fun onResponse(call: Call, response: Response) = c.resume(response) { _, r, _ -> r.close() }
  })
}

internal fun json(vararg pairs: Pair<String, Any?>) = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }
internal fun array(items: Iterable<Any?>) = JSONArray().apply { items.forEach { put(it) } }
internal fun array(vararg items: Any?) = array(items.asList())
internal fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
internal fun ByteArray.base64(): String = android.util.Base64.encodeToString(this, android.util.Base64.NO_WRAP)

/** Arguments arrive as text from some providers; text that does not parse becomes an empty object, which the tool rejects. */
internal fun parseArgs(text: String) = try {
  JSONObject(text)
} catch (_: JSONException) {
  JSONObject()
}
