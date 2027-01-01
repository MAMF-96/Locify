package com.geosleuth.data

import com.geosleuth.llm.objects
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

data class Release(val version: String, val url: String, val bytes: Long, val sha256: String)

sealed interface UpdateState {
  data object Idle : UpdateState
  data object Checking : UpdateState
  data object Current : UpdateState
  data class Available(val release: Release) : UpdateState
  data class Downloading(val percent: Int) : UpdateState
  data class Ready(val apk: File, val release: Release) : UpdateState
  data class Failed(val message: String) : UpdateState
}

/** Finds and downloads a newer APK on the repository's releases page. */
class Updater(
  private val folder: File,
  val current: String,
  private val latest: String = "https://api.github.com/repos/MAMF-96/Locify/releases/latest",
) {
  private val client = OkHttpClient()

  /** The newest release, or null if it is not newer than this app. Drafts and pre-releases are not offered. */
  suspend fun check(): Release? = withContext(Dispatchers.IO) {
    folder.deleteRecursively() // an APK that has been installed or has been replaced
    client.newCall(Request.Builder().url(latest).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
      if (r.code == 404) return@withContext null // nothing released yet
      if (!r.isSuccessful) throw IOException("GitHub answered ${r.code}")
      try {
        val json = JSONObject(r.body!!.string())
        val version = json.getString("tag_name").removePrefix("v")
        if (!newer(version, current)) return@withContext null
        val apk = json.getJSONArray("assets").objects().firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
        Release(version, apk.getString("browser_download_url"), apk.getLong("size"), apk.getString("digest").removePrefix("sha256:"))
      } catch (e: JSONException) {
        throw IOException("GitHub sent an unexpected answer", e)
      }
    }
  }

  suspend fun download(release: Release, onPercent: (Int) -> Unit): File = withContext(Dispatchers.IO) {
    folder.mkdirs()
    val apk = File(folder, "GeoSleuth-${release.version}.apk")
    val sha = MessageDigest.getInstance("SHA-256")
    client.newCall(Request.Builder().url(release.url).build()).execute().use { r ->
      if (!r.isSuccessful) throw IOException("GitHub answered ${r.code}")
      apk.outputStream().use { out ->
        val input = r.body!!.byteStream()
        val buffer = ByteArray(1 shl 16)
        var done = 0L
        var percent = 0
        while (true) {
          ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          out.write(buffer, 0, n)
          sha.update(buffer, 0, n)
          done += n
          val now = (done * 100 / release.bytes.coerceAtLeast(1)).toInt().coerceAtMost(100)
          if (now != percent) onPercent(now.also { percent = it })
        }
      }
    }
    if (sha.digest().joinToString("") { "%02x".format(it) } != release.sha256) {
      apk.delete()
      throw IOException("the downloaded file is damaged")
    }
    apk
  }

  companion object {
    /** Compares numbers, so 2.10 is newer than 2.9. */
    fun newer(a: String, b: String): Boolean {
      fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
      val (x, y) = parts(a) to parts(b)
      for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return d > 0
      }
      return false
    }
  }
}
