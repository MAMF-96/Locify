package com.geosleuth

import com.geosleuth.data.Check
import com.geosleuth.data.Step
import com.geosleuth.engine.Agent
import com.geosleuth.engine.Tools
import com.geosleuth.llm.LlmException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class EngineTest {
  @get:Rule val folder = TemporaryFolder()
  private val host = FakeHost()
  private lateinit var dir: File
  private lateinit var tools: Tools
  private val steps = mutableListOf<Step>()

  @Before fun setUp() {
    dir = folder.newFolder("case")
    tools = Tools(host, dir)
  }

  private fun run(name: String, args: String) = runBlocking { tools.run(call(name, args)) }
  private fun agent(llm: FakeLlm, max: Int = 10) = runBlocking { Agent(llm, tools, max, steps::add) {}.investigate("find it", byteArrayOf()) }

  @Test fun scriptsRunFromTheAllowListOnly() {
    assertFalse(run("run_script", """{"script":"sun.py","args":["solve","--spec","${'$'}{CLAUDE_SKILL_DIR}/data/x.json"]}""").isError)
    assertEquals("sun.py solve --spec ${host.skillDir}/data/x.json", host.ran.single())
    run("run_script", """{"script":"intake.py","args":["photo.jpg"]}""")
    assertEquals("intake.py photo.jpg --no-rev", host.ran.last())
    for (s in listOf("revimg.py", "doctor.py", "_net.py", "../evil.py")) assertTrue(s, run("run_script", """{"script":"$s","args":[]}""").isError)
    assertEquals(2, host.ran.size)
  }

  @Test fun nothingOutsideTheCaseCanBeReached() {
    File(folder.root, "secret.txt").writeText("key")
    for (p in listOf("../secret.txt", "${folder.root}/secret.txt", "\${CLAUDE_SKILL_DIR}/../../x", "a/../../secret.txt")) {
      assertTrue(p, run("read_file", """{"path":"$p"}""").isError)
      assertTrue(p, run("write_file", """{"path":"$p","text":"x"}""").isError)
      assertTrue(p, run("view_image", """{"path":"$p"}""").isError)
    }
    for (a in listOf("../secret.txt", "/etc/hosts", "--out=/sdcard/x", "--out=../x", "--proxy")) {
      assertTrue(a, run("run_script", """{"script":"sun.py","args":["$a"]}""").isError)
    }
    assertTrue(run("write_file", """{"path":"board.json","text":"{}"}""").isError)
    assertEquals("key", File(folder.root, "secret.txt").readText())
    assertTrue(run("read_file", """{"path":"${'$'}{CLAUDE_SKILL_DIR}/references/verify.md","line_count":2}""").text.startsWith("1\t#"))
  }

  @Test fun anAnswerThatFailsTheCheckComesBackOnceAndStaysMarked() {
    File(dir, "board.json").writeText("{}")
    tools = Tools(FakeHost { "  FAIL no evidence\nResult: has FAIL, fix those first" }, dir)
    val finish = """{"conclusion":"Paris","lat":48.85,"lon":2.29,"radius_m":50,"reasoning":"r","missing":"","confidence":{"city":"high","planet":"high"}}"""
    val first = run("finish", finish)
    assertTrue(first.isError && "FAIL no evidence" in first.text)
    assertNull(tools.answer)
    run("finish", finish)
    assertEquals(Check.FAILED, tools.answer!!.check)
    assertEquals(mapOf("city" to "high"), tools.answer!!.confidence)
  }

  @Test fun anAnswerWithoutABoardIsNeverCalledChecked() {
    val finish = """{"conclusion":"France","reasoning":"r","missing":"m"}"""
    run("finish", finish)
    run("finish", finish)
    assertEquals(Check.NOT_RUN, tools.answer!!.check)
    assertNull(tools.answer!!.lat)
  }

  @Test fun aQuickAnswerNeedsNoBoardAndIsNotCalledChecked() {
    tools = Tools(host, dir, quick = true)
    assertEquals(listOf("view_image", "finish"), tools.specs.map { it.name })
    val llm = FakeLlm(reply(call("finish", """{"conclusion":"Cairo","lat":30.04,"lon":31.22,"radius_m":500,"reasoning":"r","missing":"m"}""")))
    assertEquals(Check.NOT_RUN, agent(llm).check)
    assertTrue("10 replies" in llm.users.first() && host.ran.isEmpty())
  }

  @Test fun impossiblePositionsAreRejected() {
    for (p in listOf(""""lat":95,"lon":2,"radius_m":5""", """"lat":5,"radius_m":5""", """"lat":5,"lon":2""")) {
      run("finish", """{"conclusion":"x","reasoning":"r","missing":"",$p}""")
      run("finish", """{"conclusion":"x","reasoning":"r","missing":"",$p}""")
      assertNull(p, tools.answer)
    }
  }

  @Test fun loopRunsToolsAndReturnsTheAnswer() {
    File(dir, "board.json").writeText("{}")
    val llm = FakeLlm(
      reply(call("run_script", """{"script":"sun.py","args":["solve"]}"""), call("run_script", """{"script":"revimg.py","args":[]}"""), text = "Looking"),
      reply(text = "I think it is Paris"),
      reply(call("finish", """{"conclusion":"Paris","reasoning":"r","missing":""}""")),
    )
    assertEquals(Check.PASSED, agent(llm).check)
    assertEquals(listOf(false, true), llm.results.map { it.isError })
    assertTrue("finish" in llm.users.last())
  }

  @Test fun callsOfACutOffReplyDoNotRun() {
    val llm = FakeLlm(reply(call("run_script", """{"script":"sun.py","args":[]}"""), cutOff = true), reply(text = "a"), reply(text = "b"))
    assertThrows(LlmException::class.java) { agent(llm) }
    assertTrue(host.ran.isEmpty() && llm.results.single().isError)
  }

  @Test fun theStepLimitEndsTheRun() {
    val llm = FakeLlm(reply(call("list_files", "{}")))
    assertThrows(LlmException::class.java) { agent(llm, max = 3) }
    assertEquals(9, llm.results.size)
    assertTrue("budget is used up" in llm.results[2].text)
  }

  @Test fun promptContainsTheSkillWithoutItsHeader() {
    val p = Agent.systemPrompt(host.skillDir, webSearch = false)
    assertTrue("You have no web search" in p && "board.py" in p)
    assertFalse("\nname: geo-sleuth" in p)
  }
}
