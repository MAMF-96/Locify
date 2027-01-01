package com.geosleuth.engine

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ScriptResult(val code: Int, val output: String)

class Picture(val jpeg: ByteArray, val width: Int, val height: Int)

/** What the agent needs from the skill's runtime. An interface so that tests can run without Python. */
interface SkillHost {
  val skillDir: File
  suspend fun run(script: String, args: List<String>, dir: File, timeoutSeconds: Int = 900): ScriptResult
  suspend fun view(file: File, maxSide: Int, box: IntArray? = null): Picture
}

/** The bundled skill, unpacked once per app version, and the Python interpreter that runs it. */
class PythonHost(private val context: Context) : SkillHost {
  override val skillDir = File(context.filesDir, "geo-sleuth")

  // Python work outlives a cancelled caller for the moment it takes to unwind, so it has its own scope
  private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())

  private val module: PyObject by lazy {
    unpack()
    if (!Python.isStarted()) Python.start(AndroidPlatform(context))
    Python.getInstance().getModule("geo_host").also {
      it.callAttr("setup", skillDir.path, File(context.noBackupFilesDir, "models").path)
    }
  }

  override suspend fun run(script: String, args: List<String>, dir: File, timeoutSeconds: Int): ScriptResult {
    val work = scope.async {
      module.callAttr("run", script, args.toTypedArray(), dir.path, timeoutSeconds).toString()
    }
    try {
      return JSONObject(work.await()).let { ScriptResult(it.getInt("code"), it.getString("output")) }
    } catch (e: CancellationException) {
      withContext(NonCancellable + Dispatchers.IO) { module.callAttr("cancel") }
      work.cancel()
      throw e
    }
  }

  override suspend fun view(file: File, maxSide: Int, box: IntArray?): Picture = scope.async {
    val (jpeg, w, h) = module.callAttr("view", file.path, maxSide, box).asList()
    Picture(jpeg.toJava(ByteArray::class.java), w.toInt(), h.toInt())
  }.await()

  private fun unpack() {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val stamp = File(skillDir, ".version")
    val version = info.lastUpdateTime.toString()
    if (stamp.exists() && stamp.readText() == version) return
    skillDir.deleteRecursively()
    copyAssets("geo-sleuth", skillDir)
    stamp.writeText(version)
  }

  private fun copyAssets(path: String, to: File) {
    val children = context.assets.list(path).orEmpty()
    if (children.isEmpty()) {
      context.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
    } else {
      to.mkdirs()
      children.forEach { copyAssets("$path/$it", File(to, it)) }
    }
  }
}
