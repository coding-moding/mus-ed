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
    val loopWeight = loopConfidence(nonVerticalPoints(points))
    val isLoop = (loopWeight ?: 0f) >= 0.7f
    val isStrokedRegion = loopWeight != null && !isLoop
    val duration = when {
      loopWeight != null && !verticalStroke -> NoteDuration.WHOLE
      isLoop && verticalStroke -> NoteDuration.HALF
      isStrokedRegion && verticalStroke -> NoteDuration.QUARTER
      verticalStroke && points.size >= 20 -> NoteDuration.QUARTER
      verticalStroke && points.size >= 10 -> NoteDuration.EIGHTH
      verticalStroke -> NoteDuration.SIXTEENTH
      else -> return null
    }
    val startBeat = startBeatFor(centroid.x, canvasWidth)
    val stemUp = midi <= 71
    val weight = loopWeight ?: 1f

    return Note(
      id = 0L,
      staffIndex = layout.index,
      x = centroid.x,
      y = StaffLayouts.yForMidi(layout, midi),
      startBeat = startBeat,
      pitch = Pitch(midi),
      duration = duration,
      stemUp = stemUp,
      weight = weight
    )
  }

  private fun loopConfidence(points: List<Offset>): Float? {
    if (points.size < 2) return null
    val first = points.first()
    val last = points.last()
    val dStartEnd = (first - last).getDistance()
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val d = ((maxX - minX) + (maxY - minY)) / 2f
    if (d <= 0f) return null

    if (dStartEnd < d * 4f / 3f) return 0.1f

    val cx = (minX + maxX) / 2f
    val cy = (minY + maxY) / 2f
    val minD2 = (d / 4f) * (d / 4f)
    val maxD2 = d * d
    var allInner = true
    for (p in points) {
      val dx = p.x - cx
      val dy = p.y - cy
      val d2 = dx * dx + dy * dy
      if (d2 >= minD2) {
        allInner = false
        break
      }
    }
    if (allInner) return 0.5f
    for (p in points) {
      val dx = p.x - cx
      val dy = p.y - cy
      val d2 = dx * dx + dy * dy
      if (d2 < minD2 || d2 > maxD2) return null
    }
    return 0.8f
  }

  private fun nonVerticalPoints(points: List<Offset>): List<Offset> {
    val n = points.size
    if (n < 2) return points
    val remove = BooleanArray(n)
    var i = 0
    while (i < n - 1) {
      if (isVerticalSegment(points[i], points[i + 1])) {
        var j = i
        while (j + 1 < n && isVerticalSegment(points[j], points[j + 1])) j++
        if (j - i >= 3) {
          for (k in i..j) remove[k] = true
        }
        i = j
      } else {
        i++
      }
    }
    val result = points.filterIndexed { index, _ -> !remove[index] }
    return if (result.size >= 2) result else points
  }

  private fun isVerticalSegment(a: Offset, b: Offset): Boolean {
    return abs(b.x - a.x) < 1f && abs(b.y - a.y) > 5f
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
