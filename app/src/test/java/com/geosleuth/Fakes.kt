package com.geosleuth

import com.geosleuth.data.Vault
import com.geosleuth.engine.Picture
import com.geosleuth.engine.ScriptResult
import com.geosleuth.engine.SkillHost
import com.geosleuth.llm.Llm
import com.geosleuth.llm.LlmConfig
import com.geosleuth.llm.Provider
import com.geosleuth.llm.Reply
import com.geosleuth.llm.ToolCall
import com.geosleuth.llm.ToolOutput
import java.io.File
import org.json.JSONObject

/** The real skill files; scripts only record their command line. */
class FakeHost(private val checkOutput: () -> String = { "Result: pass" }) : SkillHost {
  override val skillDir = File("src/main/assets/geo-sleuth").absoluteFile
  val ran = mutableListOf<String>()

  override suspend fun run(script: String, args: List<String>, dir: File, timeoutSeconds: Int): ScriptResult {
    ran += (listOf(script) + args).joinToString(" ")
    return ScriptResult(0, if (args.firstOrNull() == "check") checkOutput() else "ok")
  }

  override suspend fun view(file: File, maxSide: Int, box: IntArray?) = Picture(byteArrayOf(1, 2, 3), 400, 300)
}

/** Plays back [replies] and records what it is given. */
class FakeLlm(private vararg val replies: Reply) : Llm(LlmConfig(Provider.CUSTOM, "", "m"), "", emptyList()) {
  val users = mutableListOf<String>()
  val results = mutableListOf<ToolOutput>()
  private var turn = 0
  override val baseUrl = ""
  override fun okhttp3.Request.Builder.auth() = this
  override fun addUser(text: String, jpeg: ByteArray?) { users += text }
  override fun addResults(results: List<Pair<ToolCall, ToolOutput>>) { this.results += results.map { it.second } }
  override suspend fun next() = replies[minOf(turn++, replies.size - 1)]
}

object PlainVault : Vault {
  override fun seal(text: String) = "sealed:" + text.reversed()
  override fun open(sealed: String) = sealed.removePrefix("sealed:").reversed()
}

fun call(name: String, args: String) = ToolCall("id-$name", name, JSONObject(args))
fun reply(vararg calls: ToolCall, text: String = "", cutOff: Boolean = false) = Reply(text, calls.asList(), cutOff, 10)
