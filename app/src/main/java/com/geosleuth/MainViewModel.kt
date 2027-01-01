package com.geosleuth

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.geosleuth.data.Case
import com.geosleuth.data.PhotoImport
import com.geosleuth.data.Status
import com.geosleuth.data.UpdateState
import com.geosleuth.data.Updater
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface Screen {
  data object Home : Screen
  data object New : Screen
  data object Settings : Screen
  data class Case(val id: String) : Screen
}

/** A photo that is being read ([photo] null), could not be read ([error]), or is ready to start. */
data class Draft(val id: String, val photo: String? = null, val error: String? = null)

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val app get() = getApplication<App>()
  private var importing: Job? = null
  val screen = MutableStateFlow<Screen>(Screen.Home)
  val draft = MutableStateFlow<Draft?>(null)
  private val updater = Updater(File(application.cacheDir, "update"), application.packageManager.getPackageInfo(application.packageName, 0).versionName.orEmpty())
  val version get() = updater.current
  val update = MutableStateFlow<UpdateState>(UpdateState.Idle)

  init {
    checkForUpdate(quiet = true)
  }

  /** [quiet]: a failure is not shown, because nobody asked for the check. */
  fun checkForUpdate(quiet: Boolean = false) {
    update.value = UpdateState.Checking
    viewModelScope.launch {
      update.value = try {
        updater.check()?.let { UpdateState.Available(it) } ?: UpdateState.Current
      } catch (e: IOException) {
        if (quiet) UpdateState.Idle else UpdateState.Failed(e.message.orEmpty())
      }
    }
  }

  fun downloadUpdate(available: UpdateState.Available) {
    update.value = UpdateState.Downloading(0)
    viewModelScope.launch {
      update.value = try {
        UpdateState.Ready(updater.download(available.release) { update.value = UpdateState.Downloading(it) }, available.release)
      } catch (e: IOException) {
        UpdateState.Failed(e.message.orEmpty())
      }
    }
  }

  fun back() {
    screen.value = when (screen.value) {
      Screen.Settings -> if (draft.value != null) Screen.New else Screen.Home
      Screen.New -> {
        discard()
        Screen.Home
      }
      else -> Screen.Home
    }
  }

  fun import(uri: Uri) {
    discard()
    val id = app.cases.newId()
    draft.value = Draft(id)
    screen.value = Screen.New
    importing = viewModelScope.launch(Dispatchers.IO) {
      val result = try {
        Draft(id, photo = PhotoImport(app, app.host).import(uri, app.cases.dir(id)))
      } catch (e: IOException) {
        Draft(id, error = e.message ?: app.getString(R.string.error_import))
      } catch (_: SecurityException) { // the other app took back access to the photo
        Draft(id, error = app.getString(R.string.error_import))
      }
      draft.compareAndSet(Draft(id), result)
    }
  }

  fun create(hint: String, quick: Boolean): Case? {
    val d = draft.value ?: return null
    val case = Case(d.id, System.currentTimeMillis(), d.photo ?: return null, hint.trim(), app.settings.preferences.value.model, Status.RUNNING, quick = quick)
    app.cases.save(case)
    draft.value = null
    screen.value = Screen.Case(case.id)
    return case
  }

  private fun discard() {
    val d = draft.value ?: return
    draft.value = null
    val old = importing // a new import replaces the field before the coroutine below runs
    old?.cancel()
    viewModelScope.launch(Dispatchers.IO) {
      old?.join()
      app.cases.delete(d.id)
    }
  }
}
