package com.geosleuth.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.geosleuth.R
import com.geosleuth.data.UpdateState
import java.io.File

/** Nothing unless there is an update to get or install. */
@Composable
fun UpdateNotice(state: UpdateState, busy: Boolean, onDownload: (UpdateState.Available) -> Unit, onInstall: (File) -> Unit) {
  val release = when (state) {
    is UpdateState.Available -> state.release
    is UpdateState.Ready -> state.release
    else -> null
  }
  if (release != null) {
    val size = android.text.format.Formatter.formatShortFileSize(LocalContext.current, release.bytes)
    Notice(stringResource(R.string.update_text, size), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer,
      Icons.Filled.Refresh, stringResource(R.string.update_available, release.version)) {
      if (state is UpdateState.Ready) {
        if (busy) Text(stringResource(R.string.update_busy), style = MaterialTheme.typography.bodyMedium)
        Button({ onInstall(state.apk) }, Modifier.padding(top = 8.dp), enabled = !busy) { Text(stringResource(R.string.update_install)) }
      } else if (state is UpdateState.Available) {
        Button({ onDownload(state) }, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.update_download)) }
      }
    }
  }
  if (state is UpdateState.Downloading) {
    Text(stringResource(R.string.update_downloading, state.percent))
    LinearProgressIndicator({ state.percent / 100f }, Modifier.fillMaxWidth())
  }
  if (state is UpdateState.Failed) {
    Text(stringResource(R.string.update_failed, state.message), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.error)
  }
}

@Composable
fun UpdateSection(
  version: String, state: UpdateState, busy: Boolean,
  onCheck: () -> Unit, onDownload: (UpdateState.Available) -> Unit, onInstall: (File) -> Unit,
) = Section(stringResource(R.string.update_title)) {
  Text(stringResource(R.string.update_version, version))
  UpdateNotice(state, busy, onDownload, onInstall)
  if (state == UpdateState.Current) Text(stringResource(R.string.update_current), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
  if (state !is UpdateState.Available && state !is UpdateState.Ready && state !is UpdateState.Downloading) {
    OutlinedButton(onCheck, enabled = state != UpdateState.Checking) {
      Text(stringResource(if (state == UpdateState.Checking) R.string.update_checking else R.string.update_check))
    }
  }
}
