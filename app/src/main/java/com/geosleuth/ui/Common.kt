package com.geosleuth.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import com.geosleuth.R
import com.geosleuth.data.Answer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) = Scaffold(
  topBar = {
    TopAppBar(
      title = { Text(title, style = MaterialTheme.typography.titleLarge) },
      navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
    )
  },
  content = content,
)

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
  Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
  content()
}

@Composable
fun Notice(text: String, container: Color, content: Color, icon: ImageVector, title: String? = null, action: @Composable () -> Unit = {}) =
  Surface(Modifier.fillMaxWidth(), RoundedCornerShape(12.dp), container, content) {
    Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.Top) {
      Icon(icon, null)
      Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text(text, style = MaterialTheme.typography.bodyMedium)
        action()
      }
    }
  }

fun coordinates(a: Answer): String? = if (a.lat == null || a.lon == null) null else
  String.format(Locale.ROOT, if ((a.radiusM ?: 0.0) >= 1000) "%.3f, %.3f" else "%.5f, %.5f", a.lat, a.lon)

fun distance(m: Double): String = if (m >= 1000) String.format(Locale.getDefault(), "%.0f km", m / 1000) else String.format(Locale.getDefault(), "%.0f m", m)
