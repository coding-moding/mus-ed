package com.mus_ed.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mus_ed.R
import com.mus_ed.musicxml.MusicXmlExporter
import java.io.IOException

@Composable
fun MusicEditorScreen() {
  val editor: EditorViewModel = viewModel()
  val context = LocalContext.current
  var showSettings by remember { mutableStateOf(false) }
  var pendingXml by remember { mutableStateOf<String?>(null) }

  val saveLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/xml")
  ) { uri ->
    val xml = pendingXml
    pendingXml = null
    if (uri != null && xml != null) {
      runCatching {
        val output = context.contentResolver.openOutputStream(uri)
          ?: throw IOException("Unable to open output stream")
        output.use { it.write(xml.toByteArray(Charsets.UTF_8)) }
      }.fold(
        onSuccess = {
          Toast.makeText(context, "MusicXML saved", Toast.LENGTH_SHORT).show()
        },
        onFailure = {
          Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show()
        }
      )
    }
  }

  val export: () -> Unit = {
    pendingXml = MusicXmlExporter.export(editor.notes.toList(), editor.staffCount)
    saveLauncher.launch("mus-ed-score.musicxml")
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .systemBarsPadding()
  ) {
    EditorToolbar(
      editor = editor,
      onExport = export,
      onOpenSettings = { showSettings = true }
    )

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    ) {
      MultiStaffCanvas(editor = editor)
      if (editor.activeRecognitionCount.value > 0) {
        Text(
          text = "Recognizing...",
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(12.dp),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    EditorControls(editor = editor, onExport = export)
  }

  if (showSettings) {
    SettingsDialog(editor = editor, onDismiss = { showSettings = false })
  }
}

@Composable
private fun EditorToolbar(
  editor: EditorViewModel,
  onExport: () -> Unit,
  onOpenSettings: () -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 8.dp, end = 4.dp, top = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = "MusEd",
      style = MaterialTheme.typography.titleLarge,
      modifier = Modifier.padding(vertical = 8.dp)
    )
    Spacer(Modifier.weight(1f))
    IconButton(onClick = onOpenSettings) {
      Icon(
        imageVector = Icons.Filled.Settings,
        contentDescription = stringResource(R.string.settings)
      )
    }
    IconButton(onClick = { menuExpanded = true }) {
      Icon(
        imageVector = Icons.Filled.MoreVert,
        contentDescription = stringResource(R.string.options)
      )
    }
    DropdownMenu(
      expanded = menuExpanded,
      onDismissRequest = { menuExpanded = false }
    ) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.settings)) },
        onClick = {
          menuExpanded = false
          onOpenSettings()
        }
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.export_musicxml)) },
        onClick = {
          menuExpanded = false
          onExport()
        }
      )
      DropdownMenuItem(
        text = {
          Text(
            stringResource(R.string.clear_all),
            color = MaterialTheme.colorScheme.error
          )
        },
        onClick = {
          menuExpanded = false
          editor.clearAll()
        }
      )
    }
  }
}

@Composable
private fun EditorControls(
  editor: EditorViewModel,
  onExport: () -> Unit
) {
  val isPlaying by editor.isPlaying
  val isPreparing by editor.isPreparingPlayback

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
  ) {
    FloatingActionButton(
      onClick = editor::togglePlayback,
      enabled = !isPreparing
    ) {
      Icon(
        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play)
      )
    }
    IconButton(onClick = { editor.zoomBy(1.2f) }) {
      Icon(
        imageVector = Icons.Filled.ZoomIn,
        contentDescription = stringResource(R.string.zoom_in)
      )
    }
    IconButton(onClick = { editor.zoomBy(1f / 1.2f) }) {
      Icon(
        imageVector = Icons.Filled.ZoomOut,
        contentDescription = stringResource(R.string.zoom_out)
      )
    }
    IconButton(onClick = onExport) {
      Icon(
        imageVector = Icons.Filled.Save,
        contentDescription = stringResource(R.string.save_musicxml)
      )
    }
  }

  if (isPreparing) {
    Text(
      text = "Preparing playback...",
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 4.dp),
      style = MaterialTheme.typography.labelSmall,
      textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
  }
}

@Composable
private fun SettingsDialog(
  editor: EditorViewModel,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.settings)) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState())
      ) {
        Text("${stringResource(R.string.tempo)}: ${editor.tempoBpm}")
        Slider(
          value = editor.tempoBpm.toFloat(),
          onValueChange = { editor.setTempo(it.toInt()) },
          valueRange = 40f..240f
        )
        Text("${stringResource(R.string.staves)}: ${editor.staffCount}")
        Slider(
          value = editor.staffCount.toFloat(),
          onValueChange = { editor.setStaffCount(it.toInt()) },
          valueRange = 2f..6f,
          steps = 4
        )
        Text("${stringResource(R.string.recognition_delay)}: ${editor.recognitionDelayMs} ms")
        Slider(
          value = editor.recognitionDelayMs.toFloat(),
          onValueChange = { editor.setRecognitionDelay(it.toInt()) },
          valueRange = 800f..2000f
        )
        Spacer(Modifier.height(8.dp))
        Text(
          if (editor.isModelLoaded) {
            "TensorFlow Lite model: loaded"
          } else {
            "TensorFlow Lite model: not found (heuristic fallback)"
          },
          style = MaterialTheme.typography.bodySmall
        )
        Text(
          "Note: place a compatible note_model.tflite in the assets folder to use TFLite.",
          style = MaterialTheme.typography.bodySmall
        )
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.close))
      }
    }
  )
}