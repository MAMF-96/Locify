package com.geosleuth.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.geosleuth.R
import com.geosleuth.data.Case
import com.geosleuth.data.Status
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  cases: List<Case>, ready: Boolean, preview: (Case) -> File,
  onNew: () -> Unit, onOpen: (Case) -> Unit, onDelete: (Case) -> Unit, onSettings: () -> Unit,
  update: @Composable () -> Unit = {},
) {
  val snackbar = remember { SnackbarHostState() }
  var deleting by remember { mutableStateOf<Case?>(null) }
  val delete by rememberUpdatedState(onDelete)
  val deleted = stringResource(R.string.home_deleted)
  val undo = stringResource(R.string.undo)
  // The files go only when the chance to undo has passed. Leaving the screen first keeps the case.
  LaunchedEffect(deleting) {
    val case = deleting ?: return@LaunchedEffect
    if (snackbar.showSnackbar(deleted, undo, duration = SnackbarDuration.Long) == SnackbarResult.Dismissed) delete(case)
    deleting = null
  }
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall) },
        actions = { IconButton(onSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) } },
      )
    },
    snackbarHost = { SnackbarHost(snackbar) },
    floatingActionButton = {
      // Material hides this text from screen readers, so the icon carries the label
      if (ready) ExtendedFloatingActionButton({ Text(stringResource(R.string.home_new)) }, { Icon(Icons.Filled.Add, stringResource(R.string.home_new)) }, onNew)
    },
  ) { padding ->
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
      item { update() }
      if (!ready) item {
        Notice(stringResource(R.string.home_setup), MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, Icons.Filled.Info) {
          Button(onSettings, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.home_setup_button)) }
        }
      }
      if (cases.isEmpty()) item {
        Column(Modifier.padding(vertical = 32.dp), Arrangement.spacedBy(12.dp)) {
          Text(stringResource(R.string.home_empty_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
          Text(stringResource(R.string.home_empty_text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      items(cases.filter { it.id != deleting?.id }, { it.id }) { case ->
        CaseRow(case, preview(case), { onOpen(case) }, { deleting?.let(onDelete); deleting = case })
        HorizontalDivider()
      }
    }
  }
}

@Composable
private fun CaseRow(case: Case, photo: File, onOpen: () -> Unit, onDelete: () -> Unit) {
  val title = case.answer?.conclusion ?: case.hint.ifBlank { stringResource(R.string.home_untitled) }
  Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    AsyncImage(photo, stringResource(R.string.home_photo), Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
      val date = DateUtils.formatDateTime(LocalContext.current, case.created, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)
      Text("${statusText(case.status)} · $date", style = MaterialTheme.typography.bodySmall,
        color = if (case.status == Status.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (case.status != Status.RUNNING) IconButton(onDelete) { Icon(Icons.Filled.Delete, stringResource(R.string.home_delete, title)) }
  }
}

@Composable
fun statusText(s: Status) = stringResource(when (s) {
  Status.RUNNING -> R.string.status_running
  Status.DONE -> R.string.status_done
  Status.FAILED -> R.string.status_failed
  Status.STOPPED -> R.string.status_stopped
})
