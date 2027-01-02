package com.geosleuth

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geosleuth.data.Answer
import com.geosleuth.data.Case
import com.geosleuth.data.PhotoImport
import com.geosleuth.data.Status
import com.geosleuth.ui.CaseScreen
import com.geosleuth.ui.GeoSleuthTheme
import com.geosleuth.ui.HomeScreen
import com.geosleuth.ui.NewCaseScreen
import com.geosleuth.ui.SettingsScreen
import com.geosleuth.ui.UpdateNotice
import com.geosleuth.ui.UpdateSection
import com.geosleuth.ui.coordinates
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
  private val model by viewModels<MainViewModel>()
  private val app get() = application as App

  // Not the photo picker: that one strips the GPS position, which is the best clue a photo can have
  private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::import) }
  private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (savedInstanceState == null) open(intent)
    setContent { GeoSleuthTheme { Content() } }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    open(intent)
  }

  private fun open(intent: Intent) {
    intent.getStringExtra(CASE)?.let { model.screen.value = Screen.Case(it) }
    if (intent.action == Intent.ACTION_SEND) {
      IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(model::import)
    }
  }

  @androidx.compose.runtime.Composable
  private fun Content() {
    val screen by model.screen.collectAsStateWithLifecycle()
    val cases by app.cases.cases.collectAsStateWithLifecycle()
    val preferences by app.settings.preferences.collectAsStateWithLifecycle()
    val draft by model.draft.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    val running = cases.any { it.status == Status.RUNNING }
    BackHandler(screen != Screen.Home) { model.back() }

    when (val s = screen) {
      Screen.Home -> HomeScreen(
        cases, preferences.ready, { File(app.cases.dir(it.id), PhotoImport.PREVIEW) },
        onNew = { pick.launch(arrayOf("image/*")) },
        onOpen = { model.screen.value = Screen.Case(it.id) },
        onDelete = { app.cases.delete(it.id) },
        onSettings = { model.screen.value = Screen.Settings },
        update = { UpdateNotice(update, running, model::downloadUpdate, ::install) },
      )
      Screen.New -> NewCaseScreen(
        draft, preferences, running, { File(app.cases.dir(it), PhotoImport.PREVIEW) },
        onBack = model::back,
        onSettings = { model.screen.value = Screen.Settings },
        onStart = { hint, quick ->
          if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
          model.create(hint, quick)?.let { InvestigationService.start(this, it, quick) }
        },
      )
      is Screen.Case -> cases.firstOrNull { it.id == s.id }?.let { case ->
        CaseScreen(
          case, app.cases.dir(case.id), canContinue = !running && preferences.ready,
          onBack = model::back,
          onStop = { InvestigationService.stop(this, case.id) },
          onContinue = { note, quick -> InvestigationService.start(this, case, quick, continued = true, note = note) },
          onMap = ::openMap,
          onShare = { share(case, it) },
          onReverseSearch = { send(File(app.cases.dir(case.id), PhotoImport.PREVIEW), null) },
        )
      }
      Screen.Settings -> SettingsScreen(app.settings, preferences, onBack = model::back) {
        UpdateSection(model.version, update, running, { model.checkForUpdate() }, model::downloadUpdate, ::install)
      }
    }
  }

  /** Android asks the user first, and refuses a file that is not signed with this app's key. */
  private fun install(apk: File) {
    val uri = FileProvider.getUriForFile(this, "$packageName.files", apk)
    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
  }

  private fun openMap(a: Answer) {
    val point = String.format(Locale.ROOT, "%.6f,%.6f", a.lat, a.lon)
    try {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point")))
    } catch (_: ActivityNotFoundException) {
      try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=${a.lat}&mlon=${a.lon}#map=17/${a.lat}/${a.lon}")))
      } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.case_no_map, Toast.LENGTH_LONG).show()
      }
    }
  }

  private fun share(case: Case, a: Answer) {
    val check = getString(when (a.check) {
      com.geosleuth.data.Check.PASSED -> R.string.check_passed
      com.geosleuth.data.Check.FAILED -> R.string.check_failed
      com.geosleuth.data.Check.NOT_RUN -> R.string.check_not_run
    })
    val text = listOfNotNull(a.conclusion, coordinates(a)?.let { getString(R.string.share_position, it) }, check, a.reasoning,
      a.missing.ifBlank { null }?.let { "${getString(R.string.missing)}: $it" }).joinToString("\n\n")
    send(a.evidenceImage?.let { File(app.cases.dir(case.id), it) }, text)
  }

  private fun send(image: File?, text: String?) {
    val intent = Intent(Intent.ACTION_SEND).setType(if (image != null) "image/*" else "text/plain")
    text?.let { intent.putExtra(Intent.EXTRA_TEXT, it) }
    if (image != null) {
      // Only this copy can be opened by other apps, never the case folder
      val folder = File(cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
      val uri = FileProvider.getUriForFile(this, "$packageName.files", image.copyTo(File(folder, image.name)))
      intent.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      intent.clipData = ClipData.newRawUri(null, uri)
    }
    startActivity(Intent.createChooser(intent, null))
  }

  companion object {
    const val CASE = "case"
  }
}
