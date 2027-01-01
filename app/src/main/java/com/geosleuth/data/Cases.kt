package com.geosleuth.data

import android.util.AtomicFile
import com.geosleuth.llm.json
import com.geosleuth.llm.objects
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class Status { RUNNING, DONE, FAILED, STOPPED }

enum class StepKind { NOTE, SCRIPT, LOOK, FILE, ERROR }

data class Step(val kind: StepKind, val title: String, val detail: String = "", val image: String? = null)

/** What board.py said about the answer. The app runs the check itself; the model cannot set this. */
enum class Check { PASSED, FAILED, NOT_RUN }

data class Answer(
  val conclusion: String,
  val lat: Double?,
  val lon: Double?,
  val radiusM: Double?,
  val headingDeg: Double?,
  val confidence: Map<String, String>,
  val captureTime: String,
  val reasoning: String,
  val missing: String,
  val evidenceImage: String?,
  val check: Check,
  val checkOutput: String,
)

data class Case(
  val id: String,
  val created: Long,
  val photo: String,
  val hint: String,
  val model: String,
  val status: Status,
  val steps: List<Step> = emptyList(),
  val answer: Answer? = null,
  val error: String? = null,
  val tokens: Long = 0,
  val quick: Boolean = false,
)

/**
 * One folder per case: the photo, case.json, and every file the scripts wrote. Deleting the folder deletes all of it.
 */
class CaseStore(private val root: File) {
  private val state = MutableStateFlow(load())
  val cases: StateFlow<List<Case>> = state

  fun dir(id: String) = File(root, id)

  operator fun get(id: String) = state.value.firstOrNull { it.id == id }

  fun newId(): String = UUID.randomUUID().toString().also { dir(it).mkdirs() }

  @Synchronized
  fun save(case: Case) {
    val file = AtomicFile(File(dir(case.id), FILE))
    val out = file.startWrite()
    try {
      out.write(case.toJson().toString().toByteArray())
      file.finishWrite(out)
    } catch (e: java.io.IOException) {
      file.failWrite(out)
      throw e
    }
    state.update { list -> (list.filter { it.id != case.id } + case).sortedByDescending { it.created } }
  }

  fun update(id: String, change: (Case) -> Case) = this[id]?.let { save(change(it)) }

  fun delete(id: String) {
    dir(id).deleteRecursively()
    state.update { list -> list.filter { it.id != id } }
  }

  private fun load(): List<Case> = root.listFiles().orEmpty().mapNotNull { dir ->
    try {
      val case = JSONObject(AtomicFile(File(dir, FILE)).readFully().decodeToString()).toCase()
      // Nothing can be running when the process has only just started
      if (case.status == Status.RUNNING) case.copy(status = Status.FAILED, error = INTERRUPTED) else case
    } catch (_: java.io.IOException) {
      dir.deleteRecursively() // the photo import was cut off before there was a case
      null
    } catch (_: JSONException) {
      null
    }
  }.sortedByDescending { it.created }

  companion object {
    private const val FILE = "case.json"
    const val INTERRUPTED = "Android closed the app while this case was running. Continue to pick it up from the saved board."
  }
}

private fun Case.toJson() = json(
  "id" to id, "created" to created, "photo" to photo, "hint" to hint, "model" to model, "status" to status.name,
  "tokens" to tokens, "error" to error, "quick" to quick,
  "steps" to JSONArray(steps.map { json("kind" to it.kind.name, "title" to it.title, "detail" to it.detail, "image" to it.image) }),
  "answer" to answer?.let {
    json("conclusion" to it.conclusion, "lat" to it.lat, "lon" to it.lon, "radius_m" to it.radiusM, "heading_deg" to it.headingDeg,
      "confidence" to JSONObject(it.confidence), "capture_time" to it.captureTime, "reasoning" to it.reasoning,
      "missing" to it.missing, "evidence_image" to it.evidenceImage, "check" to it.check.name, "check_output" to it.checkOutput)
  },
)

private fun JSONObject.toCase() = Case(
  id = getString("id"), created = getLong("created"), photo = getString("photo"), hint = getString("hint"), model = getString("model"),
  status = Status.valueOf(getString("status")), tokens = optLong("tokens"), error = text("error"), quick = optBoolean("quick"),
  steps = getJSONArray("steps").objects().map {
    Step(StepKind.valueOf(it.getString("kind")), it.getString("title"), it.getString("detail"), it.text("image"))
  },
  answer = optJSONObject("answer")?.run {
    Answer(getString("conclusion"), number("lat"), number("lon"), number("radius_m"), number("heading_deg"),
      getJSONObject("confidence").strings(), getString("capture_time"), getString("reasoning"), getString("missing"),
      text("evidence_image"), Check.valueOf(getString("check")), getString("check_output"))
  },
)

fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }

fun JSONObject.number(key: String): Double? = optDouble(key).takeIf { it.isFinite() }

fun JSONObject.strings(): Map<String, String> = keys().asSequence().associateWith { optString(it) }
