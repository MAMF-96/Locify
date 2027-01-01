package com.geosleuth.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.geosleuth.engine.SkillHost
import java.io.File
import java.io.IOException

/** Copies the photo into the case folder byte for byte, because its metadata is evidence, and makes [PREVIEW] from it. */
class PhotoImport(private val context: Context, private val host: SkillHost) {
  /** Returns the photo's file name. Throws [IOException] with a message for the user. */
  suspend fun import(uri: Uri, dir: File): String {
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The photo could not be opened.")
    val raw = File(dir, "photo.raw")
    input.use { from ->
      raw.outputStream().use { to ->
        val buffer = ByteArray(1 shl 16)
        var size = 0L
        while (true) {
          val n = from.read(buffer)
          if (n < 0) break
          size += n
          if (size > MAX_BYTES) throw IOException("The file is larger than 80 MB.")
          to.write(buffer, 0, n)
        }
      }
    }
    val photo = File(dir, "photo." + extension(raw))
    if (photo.extension == "heic") {
      convert(raw, File(dir, "photo.jpg"))
      raw.delete()
    } else {
      raw.renameTo(photo)
    }
    val name = if (photo.extension == "heic") "photo.jpg" else photo.name
    val preview = try {
      host.view(File(dir, name), 1568)
    } catch (e: com.chaquo.python.PyException) {
      throw IOException("This file is not a photo the app can read. ${e.message?.substringAfter(": ").orEmpty()}")
    }
    File(dir, PREVIEW).writeBytes(preview.jpeg)
    return name
  }

  private fun extension(file: File): String {
    val head = ByteArray(12)
    file.inputStream().use { it.read(head) }
    val text = String(head, Charsets.ISO_8859_1)
    return when {
      text.startsWith("\u0089PNG") -> "png"
      text.startsWith("RIFF") -> "webp"
      // Pillow has no HEIC or AVIF decoder on Android, but Android itself does
      text.substring(4, 8) == "ftyp" -> "heic"
      else -> "jpg"
    }
  }

  private fun convert(from: File, to: File) {
    if (Build.VERSION.SDK_INT < 28) throw IOException("HEIC photos need Android 9 or later. Export the photo as JPEG.")
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(from)) { d, info, _ ->
      d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      // A 200-megapixel photo would need 800 MB as a bitmap
      var sample = 1
      while (info.size.width.toLong() * info.size.height / (sample * sample) > MAX_PIXELS) sample *= 2
      d.setTargetSampleSize(sample)
    }
    to.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    bitmap.recycle()
    val old = ExifInterface(from)
    val new = ExifInterface(to)
    for (tag in TAGS) old.getAttribute(tag)?.let { new.setAttribute(tag, it) }
    new.setAttribute(ExifInterface.TAG_ORIENTATION, "1") // the decoder has already turned the pixels
    new.saveAttributes()
  }

  companion object {
    const val PREVIEW = "preview.jpg"
    private const val MAX_BYTES = 80L * 1024 * 1024
    private const val MAX_PIXELS = 50_000_000L
    private val TAGS = listOf(
      ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
      ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
      ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
      ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE,
      ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
      ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_IMAGE_DESCRIPTION,
    )
  }
}
