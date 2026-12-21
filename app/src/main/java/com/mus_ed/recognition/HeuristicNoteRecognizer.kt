package com.mus_ed.recognition

import com.mus_ed.model.Note
import com.mus_ed.model.NoteDuration
import com.mus_ed.model.Pitch
import com.mus_ed.model.Stroke
import com.mus_ed.model.StaffLayout
import com.mus_ed.model.StaffLayouts
import kotlin.math.roundToInt

class HeuristicNoteRecognizer {
  suspend fun recognize(
    stroke: Stroke,
    layouts: List<StaffLayout>,
    canvasWidth: Float
  ): Note {
    val points = stroke.points
    if (points.isEmpty()) {
      return Note(
        id = 0L,
        staffIndex = 0,
        x = 0f,
        y = 0f,
        startBeat = 0f,
        pitch = Pitch(60),
        duration = NoteDuration.QUARTER,
        stemUp = true
      )
    }

    val centroid = stroke.centroid
    val layout = StaffLayouts.staffForY(layouts, centroid.y)
      ?: return Note(
        id = 0L,
        staffIndex = 0,
        x = centroid.x,
        y = centroid.y,
        startBeat = 0f,
        pitch = Pitch(60),
        duration = NoteDuration.QUARTER,
        stemUp = true
      )

    val midi = StaffLayouts.midiForY(layout, centroid.y)
    val duration = when {
      points.size >= 90 -> NoteDuration.SIXTEENTH
      points.size >= 55 -> NoteDuration.EIGHTH
      points.size >= 25 -> NoteDuration.QUARTER
      else -> NoteDuration.HALF
    }
    val startBeat = startBeatFor(centroid.x, canvasWidth)
    val stemUp = midi <= 71

    return Note(
      id = 0L,
      staffIndex = layout.index,
      x = centroid.x,
      y = StaffLayouts.yForMidi(layout, midi),
      startBeat = startBeat,
      pitch = Pitch(midi),
      duration = duration,
      stemUp = stemUp
    )
  }

  private fun startBeatFor(x: Float, canvasWidth: Float): Float {
    val width = StaffLayouts.staffWidth(canvasWidth.toInt())
    if (width <= 0f) return 0f
    val raw = (((x - StaffLayouts.MARGIN_X) / width) * 8f).coerceIn(0f, 8f)
    return (raw * 4f).roundToInt() / 4f
  }
}
