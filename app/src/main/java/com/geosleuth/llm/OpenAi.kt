package com.geosleuth.llm

import okhttp3.Request
import org.json.JSONArray

/** Responses API without server-side storage: https://developers.openai.com/api/docs/guides/function-calling */
class OpenAi(config: LlmConfig, system: String, tools: List<ToolSpec>) : Llm(config, system, tools) {
  override val baseUrl = "https://api.openai.com/v1"

  override fun Request.Builder.auth() = header("Authorization", "Bearer ${config.key}")

  override fun addUser(text: String, jpeg: ByteArray?) {
    history.put(json("role" to "user", "content" to content(text, jpeg)))
  }

  override fun addResults(results: List<Pair<ToolCall, ToolOutput>>) {
    for ((call, out) in results) {
      history.put(json("type" to "function_call_output", "call_id" to call.id,
        "output" to content(if (out.isError) "ERROR: ${out.text}" else out.text, out.jpeg)))
    }
  }

  private fun content(text: String, jpeg: ByteArray?) = JSONArray().apply {
    put(json("type" to "input_text", "text" to text.ifBlank { "(no output)" }))
    jpeg?.let { put(json("type" to "input_image", "detail" to "high", "image_url" to dataUrl(it))) }
  }

  override suspend fun next(): Reply {
    val r = post("responses", json(
      "model" to config.model,
      "instructions" to system,
      "input" to history,
      "store" to false,
      "tools" to array(tools.map {
        json("type" to "function", "name" to it.name, "description" to it.description, "parameters" to it.schema, "strict" to false)
      } + json("type" to "web_search")),
    ))
    val status = r.optString("status")
    if (status == "failed") throw LlmException(r.optJSONObject("error")?.optString("message") ?: "OpenAI could not finish this step.")
    val items = r.getJSONArray("output").objects()
    items.forEach { history.put(it) }
    val parts = items.filter { it.getString("type") == "message" }.flatMap { it.getJSONArray("content").objects() }
    parts.firstOrNull { it.getString("type") == "refusal" }?.let { throw LlmException("The model declined: ${it.getString("refusal")}") }
    return Reply(
      text = parts.joinToString("") { it.optString("text") },
      calls = items.filter { it.getString("type") == "function_call" }
        .map { ToolCall(it.getString("call_id"), it.getString("name"), parseArgs(it.getString("arguments"))) },
      cutOff = status == "incomplete",
      tokens = r.optJSONObject("usage")?.optLong("total_tokens") ?: 0,
    )
  }
}

/** The older format that self-hosted and third-party servers speak. It has no web search. */
class ChatCompletions(config: LlmConfig, system: String, tools: List<ToolSpec>) : Llm(config, system, tools) {
  override val baseUrl = config.endpoint.trim().trimEnd('/').removeSuffix("/chat/completions")

  init {
    history.put(json("role" to "system", "content" to system))
  }

  override fun Request.Builder.auth() = apply { if (config.key.isNotEmpty()) header("Authorization", "Bearer ${config.key}") }

  override fun addUser(text: String, jpeg: ByteArray?) {
    history.put(json("role" to "user", "content" to JSONArray().apply {
      put(json("type" to "text", "text" to text))
      jpeg?.let { put(json("type" to "image_url", "image_url" to json("url" to dataUrl(it)))) }
    }))
  }

  override fun addResults(results: List<Pair<ToolCall, ToolOutput>>) {
    for ((call, out) in results) {
      history.put(json("role" to "tool", "tool_call_id" to call.id, "content" to if (out.isError) "ERROR: ${out.text}" else out.text))
    }
    // Tool messages hold only text here, so images follow as user messages once every call is answered
    for ((call, out) in results) out.jpeg?.let { addUser("Image returned by ${call.name} (${out.text})", it) }
  }

  override suspend fun next(): Reply {
    val r = post("chat/completions", json(
      "model" to config.model,
      "messages" to history,
      "tools" to array(tools.map {
        json("type" to "function", "function" to json("name" to it.name, "description" to it.description, "parameters" to it.schema))
      }),
    ))
    val choice = r.optJSONArray("choices")?.optJSONObject(0) ?: throw LlmException("The server sent no answer.")
    val message = choice.getJSONObject("message")
    history.put(message)
    return Reply(
      text = if (message.isNull("content")) "" else message.optString("content"),
      calls = message.optJSONArray("tool_calls")?.objects().orEmpty().map {
        val f = it.getJSONObject("function")
        ToolCall(it.getString("id"), f.getString("name"), parseArgs(f.optString("arguments")))
      },
      cutOff = choice.optString("finish_reason") == "length",
      tokens = r.optJSONObject("usage")?.optLong("total_tokens") ?: 0,
    )
  }
}

private fun dataUrl(jpeg: ByteArray) = "data:image/jpeg;base64,${jpeg.base64()}"
