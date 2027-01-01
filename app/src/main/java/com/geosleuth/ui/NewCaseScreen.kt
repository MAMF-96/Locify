package com.geosleuth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.geosleuth.Draft
import com.geosleuth.R
import com.geosleuth.data.Preferences
import java.io.File

@Composable
fun NewCaseScreen(
  draft: Draft?, preferences: Preferences, busy: Boolean, preview: (String) -> File,
  onBack: () -> Unit, onSettings: () -> Unit, onStart: (String, Boolean) -> Unit,
) = Page(stringResource(R.string.new_title), onBack) { padding ->
  var hint by rememberSaveable { mutableStateOf("") }
  var allowed by rememberSaveable { mutableStateOf(false) }
  Column(
    Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
    Arrangement.spacedBy(20.dp),
  ) {
    when {
      draft?.error != null -> {
        Notice(draft.error, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Filled.Warning)
        return@Column
      }
      draft?.photo == null -> {
        Text(stringResource(R.string.new_reading))
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return@Column
      }
    }
    AsyncImage(preview(draft.id), stringResource(R.string.case_photo), Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(12.dp)),
      contentScale = ContentScale.Fit)
    OutlinedTextField(hint, { hint = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.new_hint)) },
      supportingText = { Text(stringResource(R.string.new_hint_help)) }, minLines = 2)
    Section(stringResource(R.string.new_privacy_title)) {
      val who = if (preferences.endpoint.isNotBlank() && preferences.provider == com.geosleuth.llm.Provider.CUSTOM) preferences.endpoint else preferences.provider.label
      Text(stringResource(R.string.new_privacy_text, who), style = MaterialTheme.typography.bodyMedium)
      Text(stringResource(R.string.new_cost, preferences.model, preferences.maxSteps), style = MaterialTheme.typography.bodyMedium)
    }
    Row(Modifier.fillMaxWidth().toggleable(allowed, role = Role.Checkbox) { allowed = it }.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      Checkbox(allowed, null)
      Text(stringResource(R.string.new_permission), style = MaterialTheme.typography.bodyMedium)
    }
    if (busy) Text(stringResource(R.string.new_busy), color = MaterialTheme.colorScheme.error)
    if (preferences.ready) {
      Button({ onStart(hint, true) }, Modifier.fillMaxWidth(), enabled = allowed && !busy) { Text(stringResource(R.string.new_quick)) }
      OutlinedButton({ onStart(hint, false) }, Modifier.fillMaxWidth(), enabled = allowed && !busy) { Text(stringResource(R.string.new_start)) }
    } else {
      Button(onSettings, Modifier.fillMaxWidth()) { Text(stringResource(R.string.home_setup_button)) }
    }
    TextButton(onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.new_discard)) }
  }
}
