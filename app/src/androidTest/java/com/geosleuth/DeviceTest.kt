package com.geosleuth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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

  /** Where the time in text recognition goes: each recognizer alone, cold and warm, on empty and full images. */
  @Test fun recognizerTimes() {
    val clients = mapOf("latin" to TextRecognizerOptions.DEFAULT_OPTIONS, "chinese" to ChineseTextRecognizerOptions.Builder().build(),
      "japanese" to JapaneseTextRecognizerOptions.Builder().build(), "korean" to KoreanTextRecognizerOptions.Builder().build())
      .mapValues { TextRecognition.getClient(it.value) }
    fun picture(w: Int, h: Int, text: String) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      .also { Canvas(it).apply { drawColor(Color.WHITE); drawText(text, 40f, h / 2f, Paint().apply { textSize = 60f; isAntiAlias = true }) } }
    val pictures = mapOf("empty 600x400" to picture(600, 400, ""), "text 600x400" to picture(600, 400, "RUE CLER"), "text 2400x1350" to picture(2400, 1350, "RUE CLER"))
    Log.i("DeviceTest", "${Runtime.getRuntime().availableProcessors()} processors")
    for ((name, client) in clients) for ((kind, b) in pictures) repeat(2) {
      val t = System.nanoTime()
      Tasks.await(client.process(InputImage.fromBitmap(b, 0)))
      Log.i("DeviceTest", "$name, $kind: ${(System.nanoTime() - t) / 1_000_000} ms")
    }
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
