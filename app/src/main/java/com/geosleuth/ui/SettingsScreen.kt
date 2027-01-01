package com.geosleuth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.geosleuth.R
import com.geosleuth.data.EndpointProblem
import com.geosleuth.data.Preferences
import com.geosleuth.data.Settings
import com.geosleuth.llm.Llm
import com.geosleuth.llm.LlmException
import com.geosleuth.llm.Provider
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(settings: Settings, preferences: Preferences, onBack: () -> Unit, update: @Composable () -> Unit = {}) = Page(stringResource(R.string.settings), onBack) { padding ->
  Column(
    Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
    Arrangement.spacedBy(20.dp),
  ) {
    Section(stringResource(R.string.settings_provider)) {
      Column(Modifier.selectableGroup()) {
        Provider.entries.forEach { p ->
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(p == preferences.provider, role = Role.RadioButton) { settings.setProvider(p) },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RadioButton(p == preferences.provider, null)
            Text(p.label)
          }
        }
      }
    }
    key(preferences.provider) { Connection(settings, preferences) }
    var steps by remember { mutableFloatStateOf(preferences.maxSteps.toFloat()) }
    Section(stringResource(R.string.settings_steps, steps.roundToInt())) {
      val label = stringResource(R.string.settings_steps, steps.roundToInt())
      Slider(steps, { steps = it }, Modifier.semantics { contentDescription = label }, valueRange = 20f..200f, steps = 17,
        onValueChangeFinished = { settings.setMaxSteps(steps.roundToInt()) })
    }
    update()
    Section(stringResource(R.string.settings_about_title)) {
      Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.bodyMedium)
    }
  }
}

@Composable
private fun Connection(settings: Settings, preferences: Preferences) {
  val provider = preferences.provider
  val custom = provider == Provider.CUSTOM
  val resources = LocalResources.current
  val browser = LocalUriHandler.current
  val scope = rememberCoroutineScope()
  var endpoint by rememberSaveable { mutableStateOf(preferences.endpoint) }
  var newKey by remember { mutableStateOf("") } // not saveable: that would write the key into the instance state
  var shown by remember { mutableStateOf(false) }
  var model by rememberSaveable { mutableStateOf(preferences.model) }
  var models by remember { mutableStateOf(emptyList<String>()) }
  var menu by remember { mutableStateOf(false) }
  var testing by remember { mutableStateOf(false) }
  var outcome by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
  val problem = if (custom && endpoint.isNotBlank()) Settings.endpointProblem(endpoint) else null
  val hasKey = provider in preferences.hasKey

  if (custom) OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.settings_endpoint)) }, singleLine = true,
    isError = problem != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    supportingText = {
      Text(stringResource(when (problem) {
        EndpointProblem.NOT_A_URL -> R.string.settings_endpoint_bad
        EndpointProblem.NOT_ENCRYPTED -> R.string.settings_endpoint_http
        null -> R.string.settings_endpoint_help
      }))
    })
  OutlinedTextField(newKey, { newKey = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.settings_key)) }, singleLine = true,
    visualTransformation = if (shown) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    trailingIcon = { if (newKey.isNotEmpty()) TextButton({ shown = !shown }) { Text(stringResource(R.string.settings_key_show)) } },
    supportingText = { if (hasKey) Text(stringResource(R.string.settings_key_saved)) })
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (provider.keyPage.isNotEmpty()) TextButton({ browser.openUri(provider.keyPage) }) { Text(stringResource(R.string.settings_key_get)) }
    if (hasKey) TextButton({ settings.removeKey(provider); outcome = null }) { Text(stringResource(R.string.settings_key_remove)) }
  }
  Box {
    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.settings_model)) }, singleLine = true,
      supportingText = { Text(stringResource(R.string.settings_model_help)) },
      trailingIcon = { if (models.isNotEmpty()) TextButton({ menu = true }) { Text(stringResource(R.string.settings_choose)) } })
    DropdownMenu(menu, { menu = false }, Modifier.heightIn(max = 400.dp)) {
      models.forEach { DropdownMenuItem({ Text(it) }, { model = it; settings.setModel(provider, it); menu = false }) }
    }
  }
  Button({
    if (custom) settings.setEndpoint(endpoint)
    if (newKey.isNotBlank()) settings.setKey(provider, newKey)
    newKey = ""
    settings.setModel(provider, model)
    testing = true
    outcome = null
    scope.launch {
      outcome = try {
        models = withContext(Dispatchers.IO) { Llm.create(settings.config(), "", emptyList()).models().sorted() }
        if (model.trim() in models) true to resources.getString(R.string.settings_ok, models.size)
        else false to resources.getString(R.string.settings_model_unknown, model.trim())
      } catch (e: LlmException) {
        false to e.message.orEmpty()
      } catch (e: org.json.JSONException) {
        false to resources.getString(R.string.error_internal, e.message)
      }
      testing = false
    }
  }, Modifier.fillMaxWidth(), enabled = !testing && model.isNotBlank() && problem == null && if (custom) endpoint.isNotBlank() else hasKey || newKey.isNotBlank()) {
    Text(stringResource(if (testing) R.string.settings_testing else R.string.settings_save))
  }
  outcome?.let { (ok, text) ->
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
  }
}
