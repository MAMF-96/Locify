package com.geosleuth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.geosleuth.engine.PythonHost
import com.geosleuth.data.KeystoreVault
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What only a phone or emulator can show: Python, OpenCV, ML Kit, ONNX Runtime and the Keystore really load. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
  private val context = InstrumentationRegistry.getInstrumentation().targetContext
  private val host = PythonHost(context)
  private val dir = File(context.cacheDir, "device-test").apply { deleteRecursively(); mkdirs() }

  private fun image(name: String, text: String) {
    val b = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
    Canvas(b).apply { drawColor(Color.WHITE); drawText(text, 40f, 180f, Paint().apply { textSize = 110f; isAntiAlias = true }) }
    File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
  }

  @Test fun scriptsRun() = runBlocking {
    val r = host.run("sun.py", listOf("--help"), dir)
    assertEquals(r.output, 0, r.code)
  }

  @Test fun textIsRead() = runBlocking {
    image("sign.jpg", "RUE CLER")
    val r = host.run("ocr.py", listOf("sign.jpg"), dir)
    assertTrue(r.output, r.code == 0 && "CLER" in r.output)
  }

  /** A 9-megapixel photo with a far-away sign; the output shows how long it took. */
  @Test fun aPhonePhotoIsRead() = runBlocking {
    val b = Bitmap.createBitmap(4000, 2250, Bitmap.Config.ARGB_8888)
    Canvas(b).apply { drawColor(Color.LTGRAY); drawText("RUE CLER", 2900f, 1500f, Paint().apply { textSize = 40f; isAntiAlias = true }) }
    File(dir, "phone.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    val r = host.run("ocr.py", listOf("phone.jpg"), dir)
    Log.i("DeviceTest", r.output)
    println(r.output)
    assertTrue(r.output, r.code == 0 && "CLER" in r.output)
  }

  /** Downloads the models, so it needs a network. */
  @Test fun imagesAreCompared() = runBlocking {
    image("a.jpg", "RUE CLER")
    File(dir, "c").mkdirs()
    File(dir, "a.jpg").copyTo(File(dir, "c/same.jpg"))
    val r = host.run("match.py", listOf("rank", "--query", "a.jpg", "--images", "c", "--method", "both"), dir)
    assertEquals(r.output, 0, r.code)
  }

  @Test fun keystoreKeepsAKey() = assertEquals("sk-1", KeystoreVault().run { open(seal("sk-1")) })
}
