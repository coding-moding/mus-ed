package com.mus_ed.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import com.mus_ed.model.Note
import com.mus_ed.model.NoteDuration
import com.mus_ed.model.StaffLayout
import com.mus_ed.model.StaffLayouts

@Composable
fun MultiStaffCanvas(
  editor: EditorViewModel,
  modifier: Modifier = Modifier
) {
  val notes = editor.notes
  val pendingStrokes = editor.pendingStrokes
  val currentStroke = editor.currentStroke
  val zoom = editor.zoom
  val pan = editor.pan
  val canvasSizeValue = editor.canvasSize.value
  val staffCount = editor.staffCount

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .onSizeChanged { editor.onCanvasSize(it) }
      .pointerInput(editor) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          val positions = mutableMapOf<PointerId, Offset>()
          positions[down.id] = down.position
          var gestureType: PointerType = down.type

          var strokeActive = false
          var lastModel: Offset? = null
          var pinching = false
          var pinchPrevSpan = 0f
          var pinchPrevZoom = 1f
          var pinchCenterModel = Offset.Zero

          fun toModel(screen: Offset): Offset {
            val z = editor.zoom
            return Offset(
              (screen.x - editor.pan.x) / z,
              (screen.y - editor.pan.y) / z
            )
          }

          while (true) {
            val event = awaitPointerEvent()
            val changes = event.changes
            val pressed = changes.filter { it.pressed }

            changes.forEach { change ->
              if (change.pressed) {
                positions[change.id] = change.position
              } else {
                positions.remove(change.id)
              }
            }

            if (pressed.isEmpty()) {
              val current = editor.currentStroke
              if (current != null && current.points.size >= 2) {
                editor.endStroke()
              } else {
                editor.cancelCurrentStroke()
              }
              break
            }

            if (positions.size == 1) {
              val isDrawingGesture = when {
                editor.useStylus -> gestureType == PointerType.Stylus || gestureType == PointerType.Eraser
                else -> gestureType == PointerType.Touch
              }
              if (isDrawingGesture) {
                val change = pressed.firstOrNull { c -> c.id in positions }
                if (change != null) {
                  val model = toModel(change.position)
                  if (!strokeActive) {
                    editor.startStroke(model)
                    strokeActive = true
                    lastModel = model
                  } else {
                    val last = lastModel
                    if (last == null || (model - last).getDistance() > 1.2f) {
                      editor.extendStroke(model)
                      lastModel = model
                    }
                  }
                }
              }
            } else if (positions.size >= 2) {
              val entries = positions.entries.toList()
              if (entries.size >= 2) {
                if (!pinching) {
                  val p1 = entries[0].value
                  val p2 = entries[1].value
                  pinchCenterModel = Offset(
                    (toModel(p1).x + toModel(p2).x) / 2f,
                    (toModel(p1).y + toModel(p2).y) / 2f
                  )
                  pinchPrevSpan = (p2 - p1).getDistance().coerceAtLeast(1f)
                  pinchPrevZoom = editor.zoom
                  pinching = true
                }
                if (pinching) {
                  val p1 = entries[0].value
                  val p2 = entries[1].value
                  val span = (p2 - p1).getDistance().coerceAtLeast(1f)
                  val newZoom = (pinchPrevZoom * (span / pinchPrevSpan)).coerceIn(0.5f, 4f)
                  editor.updateZoom(newZoom)
                  val currentMidpoint = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                  editor.updatePan(
                    Offset(
                      currentMidpoint.x - pinchCenterModel.x * newZoom,
                      currentMidpoint.y - pinchCenterModel.y * newZoom
                    )
                  )
                  pinchPrevSpan = span
                  pinchPrevZoom = newZoom
                }
              }
            }
          }
        }
      },
    onDraw = {
      val layouts = StaffLayouts.compute(canvasSizeValue.height, staffCount)
      val z = zoom
      val p = pan
      val left = StaffLayouts.MARGIN_X
      val right = (canvasSizeValue.width - StaffLayouts.MARGIN_X).coerceAtLeast(left + 1f)

      for (layout in layouts) {
        val lineSpacing = layout.lineSpacing * z
        val topY = p.y + layout.top * z
        for (i in 0..4) {
          drawLine(
            color = Color(0xFF222222),
            start = Offset(p.x + left * z, topY + i * lineSpacing),
            end = Offset(p.x + right * z, topY + i * lineSpacing),
            strokeWidth = 2f
          )
        }
      }

      for (stroke in pendingStrokes) {
        drawStrokePoints(stroke.points, p, z, Color.Gray.copy(alpha = 0.8f), 3f)
      }
      currentStroke?.let { drawStrokePoints(it.points, p, z, Color.Black, 3f) }

      for (note in notes) {
        val layout = layouts.getOrNull(note.staffIndex) ?: continue
        drawNote(note, layout, p, z)
      }
    }
  )
}

private fun DrawScope.drawStrokePoints(
  points: List<Offset>,
  pan: Offset,
  zoom: Float,
  color: Color,
  width: Float
) {
  if (points.size < 2) return
  for (i in 1 until points.size) {
    val start = points[i - 1]
    val end = points[i]
    drawLine(
      color = color,
      start = Offset(pan.x + zoom * start.x, pan.y + zoom * start.y),
      end = Offset(pan.x + zoom * end.x, pan.y + zoom * end.y),
      strokeWidth = width
    )
  }
}

private fun DrawScope.drawNote(
  note: Note,
  layout: StaffLayout,
  pan: Offset,
  zoom: Float
) {
  val x = pan.x + zoom * note.x
  val y = pan.y + zoom * note.y
  val lineSpacing = layout.lineSpacing * zoom
  val headWidth = lineSpacing * 0.95f
  val headHeight = lineSpacing * 0.72f
  val left = x - headWidth / 2f
  val top = y - headHeight / 2f
  val headSize = Size(headWidth, headHeight)

  val segments = 32
  val step = 2f * PI / segments
  val rx = headWidth / 2f
  val ry = headHeight / 2f
  val angle = -45f
  val a = angle * PI / 180f
  val cosA = cos(a).toFloat()
  val sinA = sin(a).toFloat()
  var prev: Offset? = null
  for (i in 0..segments) {
    val t = i * step
    val lx = (rx * cos(t)).toFloat()
    val ly = (ry * sin(t)).toFloat()
    val p = Offset(
      (x + lx * cosA - ly * sinA).toFloat(),
      (y + lx * sinA + ly * cosA).toFloat()
    )
    if (prev != null) {
      drawLine(
        color = Color.Black,
        start = prev!!,
        end = p,
        strokeWidth = 2f
      )
    }
    prev = p
  }

  if (note.duration == NoteDuration.WHOLE) return

  val stemLength = lineSpacing * 3.2f
  val stemX = if (note.stemUp) x + headWidth / 2f else x - headWidth / 2f
  val stemEndY = if (note.stemUp) y - stemLength else y + stemLength
  drawLine(
    color = Color.Black,
    start = Offset(stemX, y),
    end = Offset(stemX, stemEndY),
    strokeWidth = 2f
  )

  if (note.duration == NoteDuration.EIGHTH || note.duration == NoteDuration.SIXTEENTH) {
    val flagLength = lineSpacing * 1.1f
    val flagEndX = stemX + flagLength * 1.1f
    val flagEndY = if (note.stemUp) stemEndY + flagLength * 0.25f else stemEndY - flagLength * 0.25f
    drawLine(
      color = Color.Black,
      start = Offset(stemX, stemEndY),
      end = Offset(flagEndX, flagEndY),
      strokeWidth = 2f
    )
  }
}
