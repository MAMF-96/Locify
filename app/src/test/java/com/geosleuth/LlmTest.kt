package com.geosleuth

import com.geosleuth.llm.Llm
import com.geosleuth.llm.LlmConfig
import com.geosleuth.llm.LlmException
import com.geosleuth.llm.Provider
import com.geosleuth.llm.ToolOutput
import com.geosleuth.llm.ToolSpec
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each provider against a local server: one tool round trip, with the exact request it would send. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class LlmTest {
  private val server = MockWebServer()
  private val spec = ToolSpec("look", "d", JSONObject("""{"type":"object","properties":{}}"""))

  @Before fun setUp() {
    Llm.retryDelay = 1
    server.start()
  }

  @After fun tearDown() = server.shutdown()

  private fun llm(p: Provider, model: String = "m", key: String = "k") =
    Llm.create(LlmConfig(p, key, model, server.url("/v1/chat/completions").toString()), "sys", listOf(spec), server.url("/v1").toString())

  /** Sends a photo, gets a call, answers it with an image, gets text. Returns the second request. */
  private fun roundTrip(llm: Llm, first: String, second: String): JSONObject = runBlocking {
    server.enqueue(MockResponse().setBody(first))
    server.enqueue(MockResponse().setBody(second))
    llm.addUser("hi", byteArrayOf(1))
    val r = llm.next()
    assertEquals("7", r.calls.single().args.getString("x"))
    llm.addResults(listOf(r.calls.single() to ToolOutput("seen", byteArrayOf(2))))
    assertEquals("done", llm.next().text)
    server.takeRequest()
    JSONObject(server.takeRequest().body.readUtf8())
  }

  @Test fun anthropic() {
    val content = """[{"type":"thinking","thinking":"","signature":"s"},{"type":"tool_use","id":"c1","name":"look","input":{"x":"7"}}]"""
    val sent = roundTrip(llm(Provider.ANTHROPIC, "claude-opus-5-6"),
      """{"stop_reason":"tool_use","content":$content}""", """{"stop_reason":"end_turn","content":[{"type":"text","text":"done"}]}""")
    val m = sent.getJSONArray("messages")
    assertEquals(JSONArray(content).toString(), m.getJSONObject(1).getJSONArray("content").toString())
    val result = m.getJSONObject(2).getJSONArray("content").getJSONObject(0)
    assertEquals("c1", result.getString("tool_use_id"))
    assertEquals("Ag==", result.getJSONArray("content").getJSONObject(0).getJSONObject("source").getString("data"))
    assertEquals("default", sent.getString("fallbacks"))
  }

  @Test fun anthropicResumesAPausedTurnAndReportsARefusal(): Unit = runBlocking {
    val llm = llm(Provider.ANTHROPIC)
    server.enqueue(MockResponse().setBody("""{"stop_reason":"pause_turn","content":[{"type":"text","text":"a"}],"container":{"id":"box"}}"""))
    server.enqueue(MockResponse().setBody("""{"stop_reason":"end_turn","content":[{"type":"text","text":"b"}]}"""))
    llm.addUser("hi")
    assertEquals("b", llm.next().text)
    server.takeRequest()
    assertEquals("box", JSONObject(server.takeRequest().body.readUtf8()).getString("container"))
    server.enqueue(MockResponse().setBody("""{"stop_reason":"refusal","content":[]}"""))
    assertThrows(LlmException::class.java) { runBlocking { llm.next() } }
  }

  @Test fun openAi() {
    val sent = roundTrip(llm(Provider.OPENAI),
      """{"status":"completed","output":[{"type":"reasoning","id":"r"},{"type":"function_call","call_id":"c1","name":"look","arguments":"{\"x\":\"7\"}"}]}""",
      """{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"done"}]}]}""")
    val input = sent.getJSONArray("input")
    assertEquals(listOf("", "reasoning", "function_call", "function_call_output"), (0 until input.length()).map { input.getJSONObject(it).optString("type") })
    assertEquals("data:image/jpeg;base64,Ag==", input.getJSONObject(3).getJSONArray("output").getJSONObject(1).getString("image_url"))
    assertEquals(false, sent.getBoolean("store"))
  }

  @Test fun gemini() {
    val sent = roundTrip(llm(Provider.GEMINI),
      """{"status":"requires_action","steps":[{"type":"thought","signature":"s"},{"type":"function_call","id":"c1","name":"look","arguments":{"x":"7"}}]}""",
      """{"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"done"}]}]}""")
    val input = sent.getJSONArray("input")
    assertEquals("s", input.getJSONObject(1).getString("signature"))
    assertEquals("c1", input.getJSONObject(3).getString("call_id"))
    assertEquals("Ag==", input.getJSONObject(3).getJSONArray("result").getJSONObject(1).getString("data"))
  }

  @Test fun geminiWorksWithAKeyThatMayNotSearch() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
    repeat(2) { server.enqueue(MockResponse().setBody("""{"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}""")) }
    val llm = llm(Provider.GEMINI)
    llm.addUser("hi")
    repeat(2) { assertEquals("ok", llm.next().text) }
    val searches = List(3) { "google_search" in server.takeRequest().body.readUtf8() }
    assertEquals(listOf(true, false, false), searches)
    assertEquals(3, server.requestCount)
  }

  @Test fun aFreeGeminiKeyGoesOnWithAnotherModelWhenTheDayIsUsedUp() = runBlocking {
    val usedUp = { MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limit exceeded (limit: 20 requests per day on Free Tier)"}}""") }
    repeat(3) { server.enqueue(usedUp()) } // with search, without, second model
    server.enqueue(MockResponse().setResponseCode(404))
    repeat(2) { server.enqueue(MockResponse().setBody("""{"status":"completed","steps":[]}""")) }
    val notes = mutableListOf<String>()
    val llm = Llm.create(LlmConfig(Provider.GEMINI, "k", "gemini-4-hydrogen"), "s", emptyList(), server.url("/").toString().trimEnd('/'))
    llm.onWait = notes::add
    llm.addUser("hi")
    repeat(2) { llm.next() }
    val models = List(6) { org.json.JSONObject(server.takeRequest().body.readUtf8()).getString("model") }
    assertEquals(listOf("gemini-4-hydrogen", "gemini-4-hydrogen", "gemini-helium", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.6-flash"), models)
    assertEquals(3, notes.size)
  }

  @Test fun aUsedUpDayIsReportedAtOnceAndOtherWaitsAreAnnounced() = runBlocking {
    repeat(2) { server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"limit: 20 requests per day"}}""")) }
    val gemini = llm(Provider.GEMINI).apply { addUser("hi") }
    val e = assertThrows(LlmException::class.java) { runBlocking { gemini.next() } }
    assertTrue("another model" in e.message!! && "20 requests per day" in e.message!!)
    assertEquals(2, server.requestCount) // with and without search, no retries
    server.enqueue(MockResponse().setResponseCode(429))
    server.enqueue(MockResponse().setBody("""{"data":[]}"""))
    val waits = mutableListOf<String>()
    llm(Provider.OPENAI).apply { onWait = waits::add }.models()
    assertTrue("Trying again" in waits.single())
  }

  @Test fun customServerPutsImagesAfterAllToolResults() {
    val sent = roundTrip(llm(Provider.CUSTOM),
      """{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"look","arguments":"{\"x\":\"7\"}"}}]}}]}""",
      """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"done"}}]}""")
    val m = sent.getJSONArray("messages")
    assertEquals(listOf("system", "user", "assistant", "tool", "user"), (0 until m.length()).map { m.getJSONObject(it).getString("role") })
  }

  @Test fun theKeyTravelsInAHeaderNeverInTheUrl() = runBlocking {
    for ((p, header) in mapOf(Provider.ANTHROPIC to "x-api-key", Provider.GEMINI to "x-goog-api-key", Provider.OPENAI to "Authorization")) {
      server.enqueue(MockResponse().setBody("""{"data":[{"id":"a"}],"models":[{"name":"models/a"}]}"""))
      assertEquals(listOf("a"), llm(p, key = "SECRET").models())
      val r = server.takeRequest()
      assertTrue("SECRET" in r.getHeader(header)!! && "SECRET" !in r.path!!)
    }
  }

  @Test fun aRejectedKeyFailsAtOnceAndAnOverloadIsRetried() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
    val e = assertThrows(LlmException::class.java) { runBlocking { llm(Provider.OPENAI).models() } }
    assertTrue("bad key" in e.message!!)
    assertEquals(1, server.requestCount)
    server.enqueue(MockResponse().setResponseCode(529))
    server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
    server.enqueue(MockResponse().setBody("""{"data":[]}"""))
    assertTrue(llm(Provider.OPENAI).models().isEmpty())
  }

  @Test fun aRedirectDoesNotCarryTheKeyAway() {
    server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere")))
    assertThrows(LlmException::class.java) { runBlocking { llm(Provider.CUSTOM).models() } }
    assertEquals(1, server.requestCount)
  }

  @Test fun aKeyThatCannotBeAHeaderIsAnErrorMessage() {
    assertThrows(LlmException::class.java) { runBlocking { llm(Provider.OPENAI, key = "k\u2026").models() } }
  }

  @Test fun cancellingStopsTheRequest() = runBlocking {
    server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
    val job = launch { llm(Provider.OPENAI).models() }
    delay(300)
    withTimeout(2000) { job.cancelAndJoin() }
    assertNull(job.children.firstOrNull())
  }
}
