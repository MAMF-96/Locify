package com.geosleuth

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.geosleuth.data.Case
import com.geosleuth.data.Status
import com.geosleuth.data.Step
import com.geosleuth.data.StepKind
import com.geosleuth.engine.Agent
import com.geosleuth.engine.Tools
import com.geosleuth.llm.Llm
import com.geosleuth.llm.LlmException
import com.geosleuth.llm.Provider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Runs one investigation at a time and keeps the process alive while the screen is off. */
class InvestigationService : Service() {
  private val app get() = application as App
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var job: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val id = intent?.getStringExtra(CASE) ?: return START_NOT_STICKY
    if (intent.action == STOP) {
      job?.cancel()
      if (job == null) stopSelf()
      return START_NOT_STICKY
    }
    if (job?.isActive == true) return START_NOT_STICKY
    try {
      ServiceCompat.startForeground(this, PROGRESS_ID, progress(id, getString(R.string.notification_starting)),
        if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    } catch (e: IllegalStateException) { // Android 15: the six hours of today are used up
      fail(id, getString(R.string.error_background, e.message))
      stopSelf()
      return START_NOT_STICKY
    }
    job = scope.launch {
      val lock = getSystemService<PowerManager>()!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "geosleuth:investigation")
      lock.acquire(MAX_HOURS * 3_600_000L)
      try {
        investigate(id, intent.getBooleanExtra(CONTINUE, false), intent.getBooleanExtra(QUICK, false), intent.getStringExtra(NOTE).orEmpty())
      } finally {
        lock.release()
        ServiceCompat.stopForeground(this@InvestigationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
    }
    return START_NOT_STICKY
  }

  /** Android 15 ends this kind of service after six hours a day. */
  override fun onTimeout(startId: Int, fgsType: Int) {
    job?.cancel()
  }

  override fun onDestroy() = scope.cancel()

  private suspend fun investigate(id: String, continued: Boolean, quick: Boolean, note: String) {
    val store = app.cases
    val case = store[id]?.copy(quick = quick) ?: return
    val dir = store.dir(id)
    val config = app.settings.config()
    fun log(step: Step) {
      store.update(id) { it.copy(steps = it.steps + step) }
      notify(PROGRESS_ID, progress(id, step.title.take(120)))
    }
    store.save(case.copy(status = Status.RUNNING, error = null, model = config.model))
    try {
      if (config.key.isEmpty() && config.provider != Provider.CUSTOM) throw LlmException(getString(R.string.error_no_key))
      if (note.isNotBlank()) log(Step(StepKind.NOTE, getString(R.string.log_user_note, note)))
      // Starting Python unpacks the skill, which the system prompt is read from
      val photo = app.host.view(File(dir, case.photo), 1568)
      val tools = Tools(app.host, dir, quick)
      val system = if (quick) Agent.QUICK_PROMPT else Agent.systemPrompt(app.host.skillDir, config.provider != Provider.CUSTOM)
      val llm = Llm.create(config, system, tools.specs)
      llm.onWait = { log(Step(StepKind.NOTE, it)) }
      val first = Agent.firstMessage(case, continued, note) +
        if (quick) "Metadata read by exif.py:\n${app.host.run("exif.py", listOf(case.photo), dir).output}" else ""
      val answer = Agent(llm, tools, if (quick) Agent.QUICK_STEPS else app.settings.preferences.value.maxSteps, ::log) { n -> store.update(id) { it.copy(tokens = it.tokens + n) } }
        .investigate(first, photo.jpeg)
      store.update(id) { it.copy(status = Status.DONE, answer = answer) }
      notify(DONE_ID, done(id, getString(R.string.notification_done), answer.conclusion))
    } catch (e: CancellationException) {
      store.update(id) { it.copy(status = Status.STOPPED) }
      throw e
    } catch (e: LlmException) {
      fail(id, e.message.orEmpty())
    } catch (e: IOException) {
      fail(id, getString(R.string.error_files, e.message))
    } catch (e: Exception) { // a provider changed its format, or Python failed: the case must not stay "running"
      fail(id, getString(R.string.error_internal, e.toString().take(500)))
    } finally {
      File(dir, Tools.CACHE).deleteRecursively()
    }
  }

  private fun fail(id: String, message: String) {
    app.cases.update(id) { it.copy(status = Status.FAILED, error = message) }
    notify(DONE_ID, done(id, getString(R.string.notification_failed), message))
  }

  private fun notify(id: Int, notification: Notification) {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
      android.os.Build.VERSION.SDK_INT < 33) {
      NotificationManagerCompat.from(this).notify(id, notification)
    }
  }

  private fun progress(id: String, text: String): Notification {
    channel(PROGRESS, R.string.channel_progress, NotificationManagerCompat.IMPORTANCE_LOW)
    return NotificationCompat.Builder(this, PROGRESS).setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(getString(R.string.notification_running)).setContentText(text).setOngoing(true).setSilent(true)
      .setContentIntent(open(id))
      .addAction(0, getString(R.string.stop), PendingIntent.getService(this, 1, intent(this, id).setAction(STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
      .build()
  }

  private fun done(id: String, title: String, text: String): Notification {
    channel(DONE, R.string.channel_done, NotificationManagerCompat.IMPORTANCE_DEFAULT)
    return NotificationCompat.Builder(this, DONE).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open(id))
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
  }

  private fun open(id: String) = PendingIntent.getActivity(this, 0,
    Intent(this, MainActivity::class.java).putExtra(MainActivity.CASE, id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

  private fun channel(id: String, name: Int, importance: Int) = NotificationManagerCompat.from(this)
    .createNotificationChannel(NotificationChannelCompat.Builder(id, importance).setName(getString(name)).build())

  companion object {
    private const val CASE = "case"
    private const val CONTINUE = "continue"
    private const val NOTE = "note"
    private const val QUICK = "quick"
    private const val STOP = "stop"
    private const val PROGRESS = "progress"
    private const val DONE = "done"
    private const val PROGRESS_ID = 1
    private const val DONE_ID = 2
    private const val MAX_HOURS = 6

    private fun intent(context: Context, id: String) = Intent(context, InvestigationService::class.java).putExtra(CASE, id)

    fun start(context: Context, case: Case, quick: Boolean, continued: Boolean = false, note: String = "") =
      ContextCompat.startForegroundService(context, intent(context, case.id).putExtra(CONTINUE, continued).putExtra(NOTE, note).putExtra(QUICK, quick))

    fun stop(context: Context, id: String) {
      context.startService(intent(context, id).setAction(STOP))
    }
  }
}
