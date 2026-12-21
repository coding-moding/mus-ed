package com.mus_ed.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mus_ed.model.Note
import com.mus_ed.model.Stroke
import com.mus_ed.model.StaffLayouts
import com.mus_ed.recognition.HeuristicNoteRecognizer
import com.mus_ed.recognition.NoteRecognitionEngine
import com.mus_ed.playback.PlaybackEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditorViewModel(application: Application) : AndroidViewModel(application) {
  private val recognitionEngine = NoteRecognitionEngine(application)
  private val fallbackRecognizer = HeuristicNoteRecognizer()
  private val playbackEngine = PlaybackEngine()

  val isModelLoaded: Boolean get() = recognitionEngine.isModelLoaded

  var staffCount by mutableStateOf(4)
    private set
  var tempoBpm by mutableStateOf(120)
    private set
  var recognitionDelayMs by mutableStateOf(2000)
    private set
  var zoom by mutableStateOf(1f)
    private set
  var pan by mutableStateOf(Offset.Zero)
    private set
  var useStylus by mutableStateOf(false)
    private set

  val canvasSize = mutableStateOf(IntSize.Zero)
  val notes = mutableStateListOf<Note>()
  val pendingStrokes = mutableStateListOf<Stroke>()
  var currentStroke by mutableStateOf<Stroke?>(null)
    private set
  val isPlaying = mutableStateOf(false)
  val isPreparingPlayback = mutableStateOf(false)
  val activeRecognitionCount = mutableStateOf(0)

  private var nextStrokeId = 1L
  private var nextNoteId = 1L
  private var pendingRecognitionJob: Job? = null

  fun onCanvasSize(size: IntSize) {
    canvasSize.value = size
  }

  fun startStroke(position: Offset) {
    pendingRecognitionJob?.cancel()
    pendingRecognitionJob = null
    currentStroke = Stroke(nextStrokeId++, listOf(position))
  }

  fun extendStroke(position: Offset) {
    val stroke = currentStroke ?: return
    val last = stroke.points.lastOrNull() ?: return
    if ((position - last).getDistance() < 1.5f) return
    currentStroke = stroke.copy(points = stroke.points + position)
  }

  fun cancelCurrentStroke() {
    currentStroke = null
  }

  fun endStroke() {
    val stroke = currentStroke ?: return
    currentStroke = null
    pendingStrokes.add(stroke)
    scheduleRecognition()
  }

  private fun scheduleRecognition() {
    pendingRecognitionJob?.cancel()
    if (pendingStrokes.isEmpty()) return
    val job = viewModelScope.launch {
      var recognitionStarted = false
      try {
        if (recognitionDelayMs > 0 && editor.currentStroke == null) {
          val remaining = recognitionDelayMs
          while (remaining > 0 && editor.currentStroke == null) {
            kotlinx.coroutines.delay(1)
            remaining -= 1
          }
          if (remaining == 0) {
            recognitionStarted = true
          }
        } else {
          recognitionStarted = true
        }
        activeRecognitionCount.value += 1
        val strokes = pendingStrokes.toList()
        pendingStrokes.clear()
        if (strokes.isEmpty()) return@launch
        val combined = Stroke(nextStrokeId++, strokes.flatMap { it.points })
        val layouts = StaffLayouts.compute(canvasSize.value.height, staffCount)
        val note = withContext(Dispatchers.Default) {
          recognitionEngine.recognize(combined, layouts, canvasSize.value.width.toFloat())
        }
        if (note != null) {
          notes.add(note.copy(id = nextNoteId++))
        }
      } catch (t: Throwable) {
        if (recognitionStarted) {
          activeRecognitionCount.value = (activeRecognitionCount.value - 1).coerceAtLeast(0)
        }
        val strokes = pendingStrokes.toList()
        pendingStrokes.clear()
        if (strokes.isNotEmpty()) {
          val combined = Stroke(nextStrokeId++, strokes.flatMap { it.points })
          val layouts = StaffLayouts.compute(canvasSize.value.height, staffCount)
          val note = fallbackRecognizer.recognize(
            combined,
            layouts,
            canvasSize.value.width.toFloat()
          )
          if (note != null) {
            notes.add(note.copy(id = nextNoteId++))
          }
        }
      } finally {
        if (recognitionStarted) {
          activeRecognitionCount.value = (activeRecognitionCount.value - 1).coerceAtLeast(0)
        }
        pendingRecognitionJob = null
      }
    }
    pendingRecognitionJob = job
  }

  fun updateZoom(value: Float) {
    zoom = value.coerceIn(0.5f, 4f)
  }

  fun updatePan(value: Offset) {
    pan = value
  }

  fun zoomBy(factor: Float) {
    val newZoom = (zoom * factor).coerceIn(0.5f, 4f)
    if (newZoom == zoom) return
    val center = Offset(canvasSize.value.width / 2f, canvasSize.value.height / 2f)
    val centerModel = Offset(
      (center.x - pan.x) / zoom,
      (center.y - pan.y) / zoom
    )
    pan = Offset(
      center.x - centerModel.x * newZoom,
      center.y - centerModel.y * newZoom
    )
    zoom = newZoom
  }

  fun togglePlayback() {
    if (playbackEngine.isPlaying) {
      playbackEngine.pause()
      isPlaying.value = false
    } else if (playbackEngine.isPaused) {
      playbackEngine.resume()
      isPlaying.value = true
    } else {
      val currentNotes = notes.toList()
      if (currentNotes.isEmpty()) {
        isPreparingPlayback.value = false
        return
      }
      isPreparingPlayback.value = true
      val tempo = tempoBpm
      viewModelScope.launch {
        try {
          playbackEngine.play(currentNotes, tempo)
          isPlaying.value = true
        } catch (t: Throwable) {
          isPlaying.value = false
        } finally {
          isPreparingPlayback.value = false
        }
      }
    }
  }

  fun setTempo(bpm: Int) {
    tempoBpm = bpm.coerceIn(40, 240)
    playbackEngine.stop()
    isPlaying.value = false
  }

  fun updateStaffCount(count: Int) {
    val newCount = count.coerceIn(2, 6)
    if (newCount == staffCount) return
    notes.removeAll { it.staffIndex >= newCount }
    staffCount = newCount
  }

  fun setRecognitionDelay(delayMs: Int) {
    recognitionDelayMs = delayMs.coerceIn(800, 2000)
  }

  fun updateUseStylus(value: Boolean) {
    useStylus = value
  }

  fun clearAll() {
    playbackEngine.stop()
    isPlaying.value = false
    isPreparingPlayback.value = false
    notes.clear()
    pendingStrokes.clear()
    currentStroke = null
    pendingRecognitionJob?.cancel()
    pendingRecognitionJob = null
    activeRecognitionCount.value = 0
  }

  override fun onCleared() {
    playbackEngine.stop()
    recognitionEngine.close()
  }
}
