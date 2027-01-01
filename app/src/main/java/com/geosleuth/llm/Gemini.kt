package com.geosleuth.llm

import okhttp3.Request
import org.json.JSONArray

/** Interactions API in stateless mode: https://ai.google.dev/gemini-api/docs/function-calling#stateless-function-calling */
class Gemini(config: LlmConfig, system: String, tools: List<ToolSpec>) : Llm(config, system, tools) {
  private var search = true
  private var answered = false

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
      ask()
    } catch (e: LlmException) {
      // Google's free tier has no search: a request that offers it gets 429 even when the model itself is free
      if (answered || !search || e.code != 429) throw e
      search = false
      ask()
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

  private suspend fun ask() = post("interactions", json(
    "model" to config.model,
    "system_instruction" to if (search) system else "$system\n\nWeb search is not available with this API key. Work without it.",
    "input" to history,
    "store" to false,
    "tools" to array(tools.map { json("type" to "function", "name" to it.name, "description" to it.description, "parameters" to it.schema) } +
      if (search) listOf(json("type" to "google_search")) else emptyList()),
  ), retryQuota = answered || !search)
}
