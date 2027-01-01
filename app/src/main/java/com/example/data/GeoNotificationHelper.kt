package com.example.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity

class GeoNotificationHelper(private val context: Context) {

  init {
    createChannel()
  }

  private fun createChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "Geo-Sleuth Investigations",
        NotificationManager.IMPORTANCE_HIGH
      ).apply {
        description = "Alerts when background photo geolocation completes"
        enableLights(true)
        enableVibration(true)
      }
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      manager.createNotificationChannel(channel)
    }
  }

  fun showJobCompletedNotification(jobId: String, locationName: String, coordinates: String) {
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra("JOB_ID", jobId)
    }

    val pendingIntent = PendingIntent.getActivity(
      context,
      jobId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_menu_mylocation)
      .setContentTitle("Location Verified: $locationName")
      .setContentText("Coordinates: $coordinates. Tap to view full OSINT evidence.")
      .setStyle(NotificationCompat.BigTextStyle()
        .bigText("Geo-Sleuth verified location at $locationName ($coordinates). Evidence image, camera heading wedge, and reasoning chain are ready."))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)

    try {
      NotificationManagerCompat.from(context).notify(jobId.hashCode(), builder.build())
    } catch (e: SecurityException) {
      // Permission not granted yet
    }
  }

  companion object {
    const val CHANNEL_ID = "geosleuth_jobs_channel"
  }
}
