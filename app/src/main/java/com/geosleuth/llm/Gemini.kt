package com.geosleuth.llm

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Interactions API in stateless mode: https://ai.google.dev/gemini-api/docs/function-calling#stateless-function-calling */
class Gemini(config: LlmConfig, system: String, tools: List<ToolSpec>) : Llm(config, system, tools) {
  private var search = true
  private var answered = false
  private var model = config.model
  private val others = ArrayDeque(FREE_MODELS - config.model)

  override val baseUrl = "https://generativelanguage.googleapis.com/v1beta"

  override fun Request.Builder.auth() = header("x-goog-api-key", config.key)

  override suspend fun models() = get("models?pageSize=1000").getJSONArray("models").objects()
    .map { it.getString("name").removePrefix("models/") }

  override fun addUser(text: String, jpeg: ByteArray?) {
    history.put(json("type" to "user_input", "content" to content(text, jpeg)))
  }

  override fun addResults(results: List<Pair<ToolCall, ToolOutput>>) {
    for ((call, out) in results) {
      history.put(json("type" to "function_result", "name" to call.name, "call_id" to call.id,
        "result" to content(if (out.isError) "ERROR: ${out.text}" else out.text, out.jpeg)))
    }
  }

  private fun content(text: String, jpeg: ByteArray?) = JSONArray().apply {
    put(json("type" to "text", "text" to text.ifBlank { "(no output)" }))
    jpeg?.let { put(json("type" to "image", "mime_type" to "image/jpeg", "data" to it.base64())) }
  }

  override suspend fun next(): Reply {
    val r = try {
      if (search) ask() else askAnyFreeModel()
    } catch (e: LlmException) {
      // Google's free tier has no search: a request that offers it gets 429 even when the model itself is free
      if (answered || !search || e.code != 429) throw e
      search = false
      askAnyFreeModel()
    }
    answered = true
    val status = r.optString("status")
    if (status == "failed" || status == "cancelled") throw LlmException("Google Gemini could not finish this step ($status).")
    val steps = r.optJSONArray("steps")?.objects().orEmpty()
    steps.forEach { history.put(it) }
    return Reply(
      text = steps.filter { it.optString("type") == "model_output" }
        .flatMap { it.optJSONArray("content")?.objects().orEmpty() }.joinToString("") { it.optString("text") },
      calls = steps.filter { it.optString("type") == "function_call" }.map {
        ToolCall(it.getString("id"), it.getString("name"), it.optJSONObject("arguments") ?: parseArgs(it.optString("arguments")))
      },
      cutOff = status == "incomplete",
      tokens = r.optJSONObject("usage")?.optLong("total_tokens") ?: 0,
    )
  }

  /** Free keys have a small daily limit for each model. Paid keys do not switch: the other model could cost more. */
  private suspend fun askAnyFreeModel(): JSONObject {
    while (true) {
      try {
        return ask()
      } catch (e: LlmException) {
        val usedUp = e.dayUsedUp && e.message.orEmpty().contains("free tier", ignoreCase = true)
        val gone = e.code == 404 && model != config.model
        if (!usedUp && !gone || others.isEmpty()) throw e
        val next = others.removeFirst()
        onWait("$model is not available on your free key right now. Going on with $next.")
        model = next
      }
    }
  }

  private suspend fun ask() = post("interactions", json(
    "model" to model,
    "system_instruction" to if (search) system else "$system\n\nWeb search is not available with this API key. Work without it.",
    "input" to history,
    "store" to false,
    "tools" to array(tools.map { json("type" to "function", "name" to it.name, "description" to it.description, "parameters" to it.schema) } +
      if (search) listOf(json("type" to "google_search")) else emptyList()),
  ), retryQuota = answered || !search)

  private companion object {
    // Free of charge in https://ai.google.dev/gemini-api/docs/pricing (January 2027), strongest first
    val FREE_MODELS = listOf("gemini-4-hydrogen", "gemini-helium", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite")
  }
}
