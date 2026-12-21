package com.mus_ed.recognition

import com.mus_ed.model.Note
import com.mus_ed.model.NoteDuration
import com.mus_ed.model.Pitch
import com.mus_ed.model.Stroke
import com.mus_ed.model.StaffLayout
import com.mus_ed.model.StaffLayouts
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.roundToInt

class HeuristicNoteRecognizer {
  suspend fun recognize(
    stroke: Stroke,
    layouts: List<StaffLayout>,
    canvasWidth: Float
  ): Note? {
    val points = stroke.points
    if (points.isEmpty()) return null

    val centroid = stroke.centroid
    val layout = StaffLayouts.staffForY(layouts, centroid.y)
      ?: return null

    val verticalStroke = hasVerticalStroke(points)
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val heightLimit = if (verticalStroke) 4f * layout.lineSpacing else 2f * layout.lineSpacing
    if ((maxY - minY) > heightLimit) return null

    val midi = StaffLayouts.midiForY(layout, centroid.y)
    val duration = when {
      isClosedLoop(points) && !verticalStroke -> NoteDuration.WHOLE
      isClosedLoop(points) && verticalStroke -> NoteDuration.HALF
      verticalStroke -> NoteDuration.QUARTER
      else -> return null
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

private fun isClosedLoop(points: List<Offset>): Boolean {
    if (points.isEmpty()) return false
    val first = points.first()
    val last = points.last()
    val d_start_end = (first - last).getDistance()
    if (points.size < 2) return false
    if (d_start_end < 5f) return true

    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.maxOf { it.y }
    val maxY = points.maxOf { it.y }
    val b = ((maxX - minX) + (maxY - minY)) / 2f
    if (b <= 0f) return false
    val cx = (minX + maxX) / 2f
    val cy = (minY + maxY) / 2f
    val minD2 = (b / 4f) * (b / 4f)
    val maxD2 = b * b
    for (p in points) {
        val dx = p.x - cx
        val dy = p.y - cy
        val d2 = dx * dx + dy * dy
        if (d2 < minD2 || d2 > maxD2) return false
    }
    return true
  }

  private fun hasVerticalStroke(points: List<Offset>): Boolean {
    for (i in 0 until points.size - 1) {
      val dx = abs(points[i + 1].x - points[i].x)
      val dy = abs(points[i + 1].y - points[i].y)
      if (dx < 1f && dy > 5f) return true
    }
    return false
  }

  private fun startBeatFor(x: Float, canvasWidth: Float): Float {
    val width = StaffLayouts.staffWidth(canvasWidth.toInt())
    if (width <= 0f) return 0f
    val raw = (((x - StaffLayouts.MARGIN_X) / width) * 8f).coerceIn(0f, 8f)
    return (raw * 4f).roundToInt() / 4f
  }
}
