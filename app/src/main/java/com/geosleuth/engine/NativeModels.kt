package com.geosleuth.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/** Called from geo_host.py by name. */
object NativeModels {
  class Output(val data: ByteArray, val shape: String)

  // Kept open: ocr.py calls once per image tile, and loading the four models takes seconds
  private val recognizers by lazy {
    listOf(TextRecognizerOptions.DEFAULT_OPTIONS, ChineseTextRecognizerOptions.Builder().build(),
      JapaneseTextRecognizerOptions.Builder().build(), KoreanTextRecognizerOptions.Builder().build()).map { TextRecognition.getClient(it) }
  }

  private var loaded: Pair<String, OrtSession>? = null

  @Synchronized
  fun infer(path: String, data: ByteArray, dtype: String, shape: String): Output {
    val env = OrtEnvironment.getEnvironment()
    // One model in memory at a time: CLIP's two halves and DINOv2 are never needed together
    val session = loaded?.takeIf { it.first == path }?.second ?: run {
      loaded?.second?.close()
      loaded = null
      env.createSession(path).also { loaded = path to it }
    }
    val dims = shape.split(",").map { it.toLong() }.toLongArray()
    val buffer = ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder()).put(data).apply { rewind() }
    val input = when (dtype) {
      "float32" -> OnnxTensor.createTensor(env, buffer.asFloatBuffer(), dims)
      "int64" -> OnnxTensor.createTensor(env, buffer.asLongBuffer(), dims)
      else -> throw IllegalArgumentException("dtype $dtype")
    }
    return input.use {
      session.run(mapOf(session.inputNames.first() to input)).use { result ->
        val out = result[0] as OnnxTensor
        val floats = out.floatBuffer
        val bytes = ByteBuffer.allocate(floats.remaining() * 4).order(ByteOrder.nativeOrder())
        bytes.asFloatBuffer().put(floats)
        Output(bytes.array(), out.info.shape.joinToString(","))
      }
    }
  }

  /**
   * Every line from the Latin, Chinese, Japanese and Korean recognizers, as JSON. ocr.py keeps the best reading per box.
   * shortcut: ML Kit has no Arabic, Cyrillic, Hebrew, Greek or Thai; the language model reads those from the photo itself.
   */
  fun ocr(png: ByteArray): String {
    val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size) ?: throw IllegalArgumentException("image could not be decoded")
    val image = InputImage.fromBitmap(bitmap, 0)
    val rows = JSONArray()
    for (task in recognizers.map { it.process(image) }) {
      for (line in Tasks.await(task).textBlocks.flatMap { it.lines }) {
        val b = line.boundingBox ?: continue
        rows.put(JSONObject().put("text", line.text).put("conf", line.confidence.toDouble())
          .put("box", JSONArray(listOf(b.left, b.top, b.right, b.bottom))))
      }
    }
    bitmap.recycle()
    return rows.toString()
  }
}
