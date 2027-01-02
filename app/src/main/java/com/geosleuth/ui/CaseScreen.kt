package com.geosleuth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.geosleuth.R
import com.geosleuth.data.Answer
import com.geosleuth.data.Case
import com.geosleuth.data.Check
import com.geosleuth.data.PhotoImport
import com.geosleuth.data.Status
import com.geosleuth.data.Step
import com.geosleuth.data.StepKind
import com.geosleuth.engine.Tools
import java.io.File
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
fun CaseScreen(
  case: Case, dir: File, canContinue: Boolean,
  onBack: () -> Unit, onStop: () -> Unit, onContinue: (String, Boolean) -> Unit,
  onMap: (Answer) -> Unit, onShare: (Answer) -> Unit, onReverseSearch: () -> Unit,
) = Page(stringResource(R.string.case_title), onBack) { padding ->
  val running = case.status == Status.RUNNING
  var showLog by rememberSaveable { mutableStateOf(false) }
  var enlarged by rememberSaveable { mutableStateOf<String?>(null) }
  enlarged?.let { Enlarged(File(dir, it)) { enlarged = null } }

  LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
    item { Picture(File(dir, PhotoImport.PREVIEW), stringResource(R.string.case_photo), if (case.answer == null) 300 else 180) { enlarged = PhotoImport.PREVIEW } }
    if (running) item { Working(case, onStop) }
    case.error?.let { item { Notice(it, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Filled.Warning, statusText(case.status)) } }
    if (case.status == Status.STOPPED) item { Notice(stringResource(R.string.retry_help), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, Icons.Filled.Info, statusText(case.status)) }
    case.answer?.takeIf { !running }?.let { a -> answer(a, dir, { enlarged = it }, { onMap(a) }, { onShare(a) }, case.quick) }
    if (!running) {
      item {
        val checkQuick = case.quick && case.answer != null
        Section(stringResource(if (checkQuick) R.string.check_quick_title else R.string.continue_title)) {
          var note by rememberSaveable { mutableStateOf("") }
          Text(stringResource(if (checkQuick) R.string.check_quick_help else if (case.answer == null) R.string.retry_help else R.string.continue_help), style = MaterialTheme.typography.bodyMedium)
          OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.continue_note)) })
          if (case.answer == null) {
            Button({ onContinue(note, true) }, enabled = canContinue) { Text(stringResource(R.string.new_quick)) }
            OutlinedButton({ onContinue(note, false) }, enabled = canContinue) { Text(stringResource(R.string.new_start)) }
          } else {
            Button({ onContinue(note, false) }, enabled = canContinue) { Text(stringResource(if (checkQuick) R.string.new_start else R.string.continue_button)) }
          }
          Text(stringResource(R.string.case_reverse_help), style = MaterialTheme.typography.bodyMedium)
          OutlinedButton(onReverseSearch) { Text(stringResource(R.string.case_reverse)) }
        }
      }
    }
    item {
      Section(stringResource(R.string.log)) {
        Text(stringResource(R.string.log_count, case.steps.size, NumberFormat.getInstance().format(case.tokens)), style = MaterialTheme.typography.bodyMedium)
        if (!running) TextButton({ showLog = !showLog }) { Text(stringResource(if (showLog) R.string.log_hide else R.string.log_show)) }
      }
    }
    // While running the newest step is on top, where it can be seen; afterwards the log reads in order
    if (running) itemsIndexed(case.steps.asReversed(), { i, _ -> case.steps.size - i }) { _, s -> StepRow(s, dir) { enlarged = it } }
    else if (showLog) itemsIndexed(case.steps, { i, _ -> i }) { _, s -> StepRow(s, dir) { enlarged = it } }
  }
}

@Composable
private fun Working(case: Case, onStop: () -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
  Text(stringResource(R.string.case_working), style = MaterialTheme.typography.headlineSmall)
  Text(case.steps.lastOrNull()?.title ?: stringResource(R.string.notification_starting), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
  LinearProgressIndicator(Modifier.fillMaxWidth())
  Text(stringResource(if (case.quick) R.string.case_working_quick else R.string.case_working_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  OutlinedButton(onStop) { Text(stringResource(R.string.stop)) }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.answer(a: Answer, dir: File, onEnlarge: (String) -> Unit, onMap: () -> Unit, onShare: () -> Unit, quick: Boolean) {
  item {
    SelectionContainer {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(a.conclusion, style = MaterialTheme.typography.headlineSmall)
        val extra = listOfNotNull(a.radiusM?.let { stringResource(R.string.case_radius, distance(it)) }, a.headingDeg?.let { stringResource(R.string.case_heading, it.roundToInt()) })
        Text(coordinates(a) ?: stringResource(R.string.case_no_point), style = Mono.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize))
        if (a.lat != null && extra.isNotEmpty()) Text(extra.joinToString(", "), style = MaterialTheme.typography.bodyLarge)
        if (a.captureTime.isNotBlank()) Text(stringResource(R.string.case_time, a.captureTime), style = MaterialTheme.typography.bodyLarge)
      }
    }
  }
  item {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (a.lat != null) Button(onMap) { Icon(Icons.Filled.Place, null); Text(stringResource(R.string.case_open_map), Modifier.padding(start = 8.dp)) }
      OutlinedButton(onShare) { Icon(Icons.Filled.Share, null); Text(stringResource(R.string.case_share), Modifier.padding(start = 8.dp)) }
    }
  }
  item {
    if (quick) Notice(stringResource(R.string.quick_text), MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, Icons.Filled.Info, stringResource(R.string.quick_title))
    else CheckNotice(a)
  }
  a.evidenceImage?.let { item { Picture(File(dir, it), stringResource(R.string.case_evidence), 480) { onEnlarge(it) } } }
  item { Confidence(a.confidence) }
  item { Section(stringResource(R.string.reasoning)) { SelectionContainer { Text(a.reasoning, style = MaterialTheme.typography.bodyLarge) } } }
  if (a.missing.isNotBlank()) item { Section(stringResource(R.string.missing)) { SelectionContainer { Text(a.missing, style = MaterialTheme.typography.bodyLarge) } } }
}

@Composable
private fun CheckNotice(a: Answer) {
  var open by rememberSaveable { mutableStateOf(false) }
  val c = MaterialTheme.colorScheme
  val passed = a.check == Check.PASSED
  Notice(
    stringResource(if (passed) R.string.check_passed_text else R.string.check_failed_text),
    if (passed) c.secondaryContainer else c.tertiaryContainer, if (passed) c.onSecondaryContainer else c.onTertiaryContainer,
    if (passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
    stringResource(when (a.check) {
      Check.PASSED -> R.string.check_passed
      Check.FAILED -> R.string.check_failed
      Check.NOT_RUN -> R.string.check_not_run
    }),
  ) {
    TextButton({ open = !open }) { Text(stringResource(R.string.check_details), color = if (passed) c.onSecondaryContainer else c.onTertiaryContainer) }
    if (open) SelectionContainer { Text(a.checkOutput, style = Mono) }
  }
}

@Composable
private fun Confidence(levels: Map<String, String>) = Section(stringResource(R.string.confidence)) {
  val names = listOf(R.string.level_city, R.string.level_area, R.string.level_road, R.string.level_building, R.string.level_floor)
  Tools.LEVELS.zip(names).forEach { (level, name) ->
    val value = levels[level]
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 4.dp), Arrangement.SpaceBetween) {
      Text(stringResource(name), style = MaterialTheme.typography.bodyLarge)
      Text(stringResource(when (value) {
        "high" -> R.string.high
        "medium" -> R.string.medium
        "low" -> R.string.low
        else -> R.string.unrated
      }), style = MaterialTheme.typography.labelLarge, color = when (value) {
        "high" -> MaterialTheme.colorScheme.secondary
        "medium" -> MaterialTheme.colorScheme.tertiary
        "low" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      })
    }
  }
}

@Composable
private fun StepRow(s: Step, dir: File, onEnlarge: (String) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
  when (s.kind) {
    StepKind.NOTE -> SelectionContainer { Text(s.title, style = MaterialTheme.typography.bodyLarge) }
    StepKind.SCRIPT -> SelectionContainer { Text("${s.title.substringBefore(' ')} ${s.detail}".trim(), style = Mono, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    StepKind.ERROR -> {
      var open by rememberSaveable { mutableStateOf(false) }
      Text("${s.title}: ${s.detail}", Modifier.clickable { open = !open }, MaterialTheme.colorScheme.error, style = Mono, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
    }
    StepKind.LOOK, StepKind.FILE -> Text("${s.title} ${s.detail}".trim(), style = Mono, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  s.image?.let { Picture(File(dir, it), it, 140) { onEnlarge(it) } }
  HorizontalDivider(Modifier.padding(top = 8.dp))
}

@Composable
private fun Picture(file: File, description: String, maxHeight: Int, onClick: () -> Unit) = AsyncImage(
  file, description,
  Modifier.fillMaxWidth().heightIn(max = maxHeight.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.case_enlarge), onClick = onClick),
  contentScale = ContentScale.Fit,
)

@Composable
private fun Enlarged(file: File, onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  val state = rememberTransformableState { zoom, pan, _ ->
    scale = (scale * zoom).coerceIn(1f, 8f)
    offset = if (scale == 1f) Offset.Zero else offset + pan * scale
  }
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    AsyncImage(file, file.name, Modifier.fillMaxSize().transformable(state)
      .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y), contentScale = ContentScale.Fit)
    IconButton(onClose, Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(8.dp)) { Icon(Icons.Filled.Close, stringResource(R.string.back), tint = Color.White) }
  }
}
