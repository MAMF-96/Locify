package com.geosleuth.llm

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** https://platform.claude.com/docs/en/api/messages */
class Anthropic(config: LlmConfig, system: String, tools: List<ToolSpec>) : Llm(config, system, tools) {
  override val baseUrl = "https://api.anthropic.com/v1"
  private val fallbacks = Regex("claude-(opus-5|fable-5|sonnet-5-[56])").containsMatchIn(config.model)
  private val old = Regex("-4-5|haiku-4").containsMatchIn(config.model) // no adaptive thinking, first web tools
  private var container: String? = null // code execution state behind web search, needed again on the next request

  override fun Request.Builder.auth() = header("x-api-key", config.key).header("anthropic-version", "2026-10-21")
    .apply { if (fallbacks) header("anthropic-beta", "server-side-fallback-2026-07-01") }

  override suspend fun models() = get("models?limit=1000").getJSONArray("data").objects().map { it.getString("id") }

  override fun addUser(text: String, jpeg: ByteArray?) {
    history.put(json("role" to "user", "content" to blocks(text, jpeg)))
  }

  override fun addResults(results: List<Pair<ToolCall, ToolOutput>>) {
    history.put(json("role" to "user", "content" to array(results.map { (call, out) ->
      json("type" to "tool_result", "tool_use_id" to call.id, "content" to blocks(out.text, out.jpeg), "is_error" to out.isError)
    })))
  }

  private fun blocks(text: String, jpeg: ByteArray?) = JSONArray().apply {
    jpeg?.let {
      put(json("type" to "image", "source" to json("type" to "base64", "media_type" to "image/jpeg", "data" to it.base64())))
    }
    put(json("type" to "text", "text" to text.ifBlank { "(no output)" }))
  }

  override suspend fun next(): Reply {
    var tokens = 0L
    repeat(MAX_RESUMES) {
      val r = post("messages", body())
      r.optJSONObject("usage")?.let { u ->
        tokens += listOf("input_tokens", "cache_creation_input_tokens", "cache_read_input_tokens", "output_tokens").sumOf { u.optLong(it) }
      }
      r.optJSONObject("container")?.let { container = it.getString("id") }
      val stop = r.optString("stop_reason")
      if (stop == "refusal") throw LlmException("The model declined this request.")
      if (stop == "model_context_window_exceeded") throw LlmException("The investigation became too long for this model.")
      val content = r.getJSONArray("content")
      // The API refuses an empty message inside a conversation
      if (content.length() > 0) history.put(json("role" to "assistant", "content" to content))
      if (stop != "pause_turn") {
        val parts = content.objects()
        return Reply(
          text = parts.filter { it.getString("type") == "text" }.joinToString("") { it.getString("text") },
          calls = parts.filter { it.getString("type") == "tool_use" }
            .map { ToolCall(it.getString("id"), it.getString("name"), it.getJSONObject("input")) },
          cutOff = stop != "tool_use" && stop != "end_turn",
          tokens = tokens,
        )
      }
    }
    throw LlmException("The web search did not finish.")
  }

  private fun body(): JSONObject = json(
    "model" to config.model,
    "max_tokens" to 16000,
    "system" to system,
    "messages" to history,
    "cache_control" to json("type" to "ephemeral"),
    "tools" to array(tools.map { json("name" to it.name, "description" to it.description, "input_schema" to it.schema) } + listOf(
      json("type" to if (old) "web_search_20250305" else "web_search_20260318", "name" to "web_search", "max_uses" to 5),
      json("type" to if (old) "web_fetch_20250910" else "web_fetch_20260318", "name" to "web_fetch", "max_uses" to 5, "max_content_tokens" to 20000),
    )),
  ).apply {
    if (!old) {
      put("thinking", json("type" to "adaptive"))
      put("output_config", json("effort" to "medium"))
    }
    if (fallbacks) put("fallbacks", "default")
    container?.let { put("container", it) }
  }

  private companion object {
    const val MAX_RESUMES = 6
  }
}
