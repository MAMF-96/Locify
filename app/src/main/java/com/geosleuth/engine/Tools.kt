package com.geosleuth.engine

import com.geosleuth.data.Answer
import com.geosleuth.data.Check
import com.geosleuth.data.Step
import com.geosleuth.data.StepKind
import com.geosleuth.data.number
import com.geosleuth.data.strings
import com.geosleuth.data.text
import com.geosleuth.llm.ToolCall
import com.geosleuth.llm.ToolOutput
import com.geosleuth.llm.ToolSpec
import com.geosleuth.llm.array
import com.geosleuth.llm.json
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A mistake in a tool call. The text goes back to the model so that it can correct itself. */
private class BadCall(message: String) : Exception(message)

/**
 * The tools the model works with. Everything it can touch lies in the case folder (read and write) or the skill
 * folder (read only): web pages it reads may try to talk it into something, so the limits are enforced here.
 * [quick]: the model only zooms and answers, so there is no board and nothing to check.
 */
class Tools(private val host: SkillHost, private val dir: File, val quick: Boolean = false) {
  private val skill = host.skillDir
  private var imageBytes = 0L
  private var failedChecks = 0

  val scripts: List<String> = File(skill, "scripts").list().orEmpty()
    .filter { it.endsWith(".py") && !it.startsWith("_") && it !in NOT_ON_ANDROID }.sorted()

  /** Set once the model has handed in its answer. */
  var answer: Answer? = null
    private set

  val specs = listOf(
    ToolSpec("run_script", "Run one script of the skill, as `uv run \${CLAUDE_SKILL_DIR}/scripts/<script> <args>` would. " +
      "The working directory is the case folder. Returns the exit code and the printed output.",
      schema("script" to json("type" to "string", "enum" to array(scripts)),
        "args" to json("type" to "array", "items" to json("type" to "string"), "description" to "One entry per argument, without shell quoting"),
        required = listOf("script", "args"))),
    ToolSpec("view_image", "Look at an image in the case folder. Without a box you see all of it at no more than $VIEW_SIDE px; " +
      "a box of upright pixel coordinates zooms in.",
      schema("path" to STRING, "box" to json("type" to "array", "items" to json("type" to "integer"), "description" to "x0, y0, x1, y1"),
        required = listOf("path"))),
    ToolSpec("read_file", "Read a text file from the case folder or from \${CLAUDE_SKILL_DIR} (references, regions, data).",
      schema("path" to STRING, "start_line" to json("type" to "integer"), "line_count" to json("type" to "integer"), required = listOf("path"))),
    ToolSpec("write_file", "Write a text file in the case folder, for example the spec for evidence.py.",
      schema("path" to STRING, "text" to STRING, required = listOf("path", "text"))),
    ToolSpec("list_files", "List the files in the case folder.", schema(required = emptyList())),
    ToolSpec("finish", "Hand in the final answer. The app then runs `board.py report` and `board.py check` itself and shows the user the outcome. " +
      "If the check fails the first time, you get its output back to fix what can be fixed. Leave out lat and lon when no point is supported.",
      schema(
        "conclusion" to json("type" to "string", "description" to "One sentence: place, camera position, heading"),
        "lat" to json("type" to "number", "description" to "WGS84"), "lon" to json("type" to "number", "description" to "WGS84"),
        "radius_m" to json("type" to "number", "description" to "Error radius in meters. Required with lat and lon."),
        "heading_deg" to json("type" to "number"),
        "confidence" to json("type" to "object", "description" to "Only the levels you can rate",
          "properties" to JSONObject().apply { LEVELS.forEach { put(it, json("type" to "string", "enum" to array("high", "medium", "low"))) } }),
        "capture_time" to STRING,
        "reasoning" to json("type" to "string", "description" to "Clue, inference, command run, file produced, for each step. Plain text without Markdown."),
        "missing" to json("type" to "string", "description" to "What was not checked or could not be settled, and what would settle it"),
        "evidence_image" to json("type" to "string", "description" to "Output of evidence.py"),
        required = listOf("conclusion", "reasoning", "missing"))),
  ).filter { !quick || it.name in QUICK }

  fun describe(call: ToolCall): Step = when (call.name) {
    "run_script" -> Step(StepKind.SCRIPT, "${call.args.optString("script")} ${args(call.args).firstOrNull().orEmpty()}".trim(), args(call.args).joinToString(" "))
    "view_image" -> Step(StepKind.LOOK, call.args.optString("path"), image = call.args.optString("path").takeIf { caseFile(it)?.isFile == true })
    else -> Step(StepKind.FILE, call.name, call.args.optString("path"))
  }

  suspend fun run(call: ToolCall): ToolOutput = try {
    when (call.name) {
      "run_script" -> script(call.args.need("script"), args(call.args))
      "view_image" -> look(call.args)
      "read_file" -> ToolOutput(read(call.args))
      "write_file" -> ToolOutput(write(call.args.need("path"), call.args.optString("text")))
      "list_files" -> ToolOutput(dir.walk().onEnter { it.name != CACHE }.filter { it.isFile && it.name != "case.json" }
        .joinToString("\n") { "${it.relativeTo(dir)} (${it.length()} bytes)" })
      "finish" -> finish(call.args)
      else -> throw BadCall("there is no tool ${call.name}")
    }
  } catch (e: BadCall) {
    ToolOutput(e.message.orEmpty(), isError = true)
  } catch (e: java.io.IOException) {
    ToolOutput("file error: ${e.message}", isError = true)
  } catch (e: com.chaquo.python.PyException) {
    ToolOutput(e.message.orEmpty(), isError = true)
  }

  private fun args(o: JSONObject): List<String> = o.optJSONArray("args")?.let { a -> (0 until a.length()).map { a.get(it).toString() } }.orEmpty()

  private fun JSONObject.need(key: String) = text(key) ?: throw BadCall("$key is missing")

  /** The file, if [path] lies in the case folder. */
  private fun caseFile(path: String): File? = File(dir, path).canonicalFile.takeIf { it.within(dir) && !path.startsWith("/") }

  private fun File.within(folder: File) = path.startsWith(folder.canonicalPath + File.separator)

  private fun readable(path: String): File {
    val f = if (path.startsWith(SKILL_VAR)) File(skill, path.removePrefix(SKILL_VAR)).canonicalFile.takeIf { it.within(skill) } else caseFile(path)
    return f ?: throw BadCall("$path is outside the case folder and the skill folder")
  }

  private suspend fun script(name: String, args: List<String>): ToolOutput {
    if (name !in scripts) throw BadCall(NOT_ON_ANDROID[name] ?: "there is no script $name")
    for (a in args) {
      val path = a.substringAfter('=')
      if (a.startsWith("--proxy")) throw BadCall("--proxy is not available")
      if (path.split('/').any { it == ".." } || path.startsWith("/")) throw BadCall("$a: only paths inside the case folder are allowed")
    }
    val full = args.map { it.replace(SKILL_VAR.dropLast(1), skill.path) } +
      listOfNotNull("--no-rev".takeIf { name == "intake.py" && it !in args })
    val r = host.run(name, full, dir)
    return ToolOutput("exit code ${r.code}\n${r.output}", isError = r.code != 0)
  }

  private suspend fun look(a: JSONObject): ToolOutput {
    if (imageBytes > IMAGE_BUDGET) throw BadCall("the image budget of this case is used up; decide with what you have seen")
    val path = a.need("path")
    val file = readable(path).takeIf { it.isFile } ?: throw BadCall("$path does not exist")
    val box = a.optJSONArray("box")?.let { b -> IntArray(b.length()) { b.optInt(it) } }
    if (box != null && box.size != 4) throw BadCall("box needs four numbers")
    val p = host.view(file, VIEW_SIDE, box)
    imageBytes += p.jpeg.size
    return ToolOutput("$path, full size ${p.width}x${p.height}" + if (box != null) ", box ${box.joinToString(",")}" else "", p.jpeg)
  }

  private fun read(a: JSONObject): String {
    val file = readable(a.need("path")).takeIf { it.isFile } ?: throw BadCall("${a.optString("path")} does not exist")
    val start = a.optInt("start_line", 1).coerceAtLeast(1)
    val lines = file.useLines { l -> l.drop(start - 1).take(a.optInt("line_count", 400).coerceIn(1, 1000)).toList() }
    val text = lines.withIndex().joinToString("\n") { (i, l) -> "${start + i}\t$l" }
    return if (text.length <= READ_LIMIT) text else text.take(READ_LIMIT) + "\n[cut; read fewer lines]"
  }

  private fun write(path: String, text: String): String {
    val file = caseFile(path)?.takeIf { it.name != "case.json" } ?: throw BadCall("$path is outside the case folder")
    // The board is the record of what was really checked, so only board.py may change it
    if (file.name == "board.json") throw BadCall("use board.py to change the board")
    file.parentFile?.mkdirs()
    file.writeText(text)
    return "wrote $path"
  }

  private suspend fun finish(a: JSONObject): ToolOutput {
    val lat = a.number("lat")
    val lon = a.number("lon")
    val radius = a.number("radius_m")
    if ((lat == null) != (lon == null)) throw BadCall("give both lat and lon, or neither")
    if (lat != null && lon != null) {
      if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw BadCall("lat or lon is out of range")
      if (radius == null || radius <= 0) throw BadCall("radius_m is required with lat and lon")
    }
    val evidence = a.text("evidence_image")?.takeIf { caseFile(it)?.isFile == true }
    val result = json("conclusion" to a.need("conclusion"), "lat" to lat, "lon" to lon, "radius_m" to radius, "evidence_image" to evidence)
    File(dir, "result.json").writeText(result.toString(1))

    var check = Check.NOT_RUN
    var output = "There is no board.json, so nothing could be checked."
    if (File(dir, "board.json").exists()) {
      val report = host.run("board.py", listOf("report", "--merge", "result.json"), dir)
      val r = host.run("board.py", listOf("check"), dir)
      val mismatch = report.output.lines().filter { it.startsWith("WARN result.json") }
      output = (mismatch + r.output.trim()).joinToString("\n")
      check = if (r.code == 0 && mismatch.isEmpty() && "Result: pass" in r.output) Check.PASSED else Check.FAILED
    }
    if (!quick && check != Check.PASSED && failedChecks++ == 0) {
      throw BadCall("Not accepted yet. Fix what can be fixed, then call finish again; the second answer is final and shown with this check result.\n$output")
    }
    val levels = a.optJSONObject("confidence")?.strings().orEmpty().filterKeys { it in LEVELS }
    answer = Answer(a.need("conclusion"), lat, lon, radius, a.number("heading_deg"), levels, a.text("capture_time").orEmpty(),
      a.need("reasoning"), a.text("missing").orEmpty(), evidence, check, output)
    return ToolOutput("accepted")
  }

  companion object {
    val LEVELS = listOf("city", "area", "road", "building", "floor")
    const val CACHE = ".geo-cache"
    private val QUICK = setOf("view_image", "finish")
    private const val SKILL_VAR = "\${CLAUDE_SKILL_DIR}/"
    private const val VIEW_SIDE = 1568
    private const val READ_LIMIT = 24_000

    // Every request repeats the whole conversation; Anthropic accepts 32 MB, and Base64 adds a third
    private const val IMAGE_BUDGET = 18_000_000L
    private val STRING = json("type" to "string")
    private val NOT_ON_ANDROID = mapOf(
      "revimg.py" to "revimg.py needs a desktop browser and is not available on Android. Use your web search, and say in the answer that reverse image search was not done.",
      "doctor.py" to "doctor.py checks a desktop setup and does not apply here.",
      "refresh.py" to "refresh.py maintains the skill's own data and does not apply here.",
    )

    private fun schema(vararg properties: Pair<String, JSONObject>, required: List<String>) =
      json("type" to "object", "properties" to JSONObject().apply { properties.forEach { (k, v) -> put(k, v) } }, "required" to JSONArray(required))
  }
}
