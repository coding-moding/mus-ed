package com.mus_ed.recognition

import android.content.Context
import com.mus_ed.model.Note
import com.mus_ed.model.Stroke
import com.mus_ed.model.StaffLayout

class NoteRecognitionEngine(context: Context) : AutoCloseable {
  private val tflite = TfliteNoteRecognizer(context)
  private val fallback = HeuristicNoteRecognizer()

  val isModelLoaded: Boolean get() = tflite.isModelLoaded

  suspend fun recognize(
    stroke: Stroke,
    layouts: List<StaffLayout>,
    canvasWidth: Float
  ): Note? {
    return tflite.recognize(stroke, layouts, canvasWidth)
      ?: fallback.recognize(stroke, layouts, canvasWidth)
  }

  override fun close() {
    tflite.close()
  }
}
