package com.geosleuth

import com.geosleuth.data.Updater
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class UpdaterTest {
  @get:Rule val folder = TemporaryFolder()
  @get:Rule val server = MockWebServer()

  private fun updater(version: String) = Updater(File(folder.root, "u"), version, server.url("/latest").toString())

  private fun release(tag: String, sha: String) = MockResponse().setBody(
    """{"tag_name":"$tag","assets":[{"name":"notes.txt"},{"name":"a.apk","size":3,"digest":"sha256:$sha","browser_download_url":"${server.url("/a.apk")}"}]}""")

  @Test fun versionsCompareAsNumbers() {
    assertTrue(Updater.newer("2.10.0", "2.9") && Updater.newer("3", "2.9.9"))
    assertFalse(Updater.newer("2.1.0", "2.1") || Updater.newer("2.0.9", "2.1") || Updater.newer("junk", "2.1"))
  }

  @Test fun aNewerReleaseIsDownloadedAndVerified(): Unit = runBlocking {
    val sha = MessageDigest.getInstance("SHA-256").digest("apk".toByteArray()).joinToString("") { "%02x".format(it) }
    server.enqueue(release("v2.2.0", sha))
    server.enqueue(MockResponse().setBody("apk"))
    val u = updater("2.1.0")
    assertEquals("apk", u.download(u.check()!!) {}.readText())
  }

  @Test fun aDamagedDownloadIsRefused(): Unit = runBlocking {
    server.enqueue(release("v2.2.0", "00"))
    server.enqueue(MockResponse().setBody("apk"))
    val u = updater("2.1.0")
    val r = u.check()!!
    assertThrows(IOException::class.java) { runBlocking { u.download(r) {} } }
    assertTrue(File(folder.root, "u").list()!!.isEmpty())
  }

  @Test fun nothingNewMeansNoUpdate(): Unit = runBlocking {
    server.enqueue(release("v2.1.0", "00"))
    server.enqueue(MockResponse().setResponseCode(404))
    assertNull(updater("2.1.0").check())
    assertNull(updater("2.1.0").check())
  }
}
