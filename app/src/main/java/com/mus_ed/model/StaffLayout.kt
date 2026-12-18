package com.mus_ed.model

import kotlin.math.abs
import kotlin.math.roundToInt

data class StaffLayout(
  val index: Int,
  val top: Float,
  val lineSpacing: Float
) {
  val bottom: Float get() = top + 4f * lineSpacing
  val middle: Float get() = top + 2f * lineSpacing
}

object StaffLayouts {
  const val E4_MIDI = 64
  const val MIN_MIDI = 55
  const val MAX_MIDI = 82
  const val MARGIN_X = 56f
  const val TOP_MARGIN = 40f
  const val BOTTOM_MARGIN = 40f

  fun compute(canvasHeight: Int, staffCount: Int): List<StaffLayout> {
    if (staffCount <= 0) return emptyList()
    val height = canvasHeight.coerceAtLeast(1).toFloat()
    val usable = (height - TOP_MARGIN - BOTTOM_MARGIN).coerceAtLeast(1f)
    val blockHeight = usable / staffCount
    val staffHeight = blockHeight * 0.78f
    val lineSpacing = staffHeight / 4f
    val firstTop = TOP_MARGIN + (blockHeight - staffHeight) / 2f
    return List(staffCount) { index ->
      StaffLayout(index, firstTop + index * blockHeight, lineSpacing)
    }
  }

  fun yForMidi(layout: StaffLayout, midi: Int): Float {
    val bottomLine = layout.top + 4f * layout.lineSpacing
    return bottomLine - (midi - E4_MIDI) * layout.lineSpacing / 2f
  }

  fun midiForY(layout: StaffLayout, y: Float): Int {
    val bottomLine = layout.top + 4f * layout.lineSpacing
    return (E4_MIDI + 2f * (bottomLine - y) / layout.lineSpacing)
      .roundToInt()
      .coerceIn(MIN_MIDI, MAX_MIDI)
  }

  fun staffForY(layouts: List<StaffLayout>, y: Float): StaffLayout? {
    if (layouts.isEmpty()) return null
    layouts.firstOrNull { y >= it.top - it.lineSpacing && y <= it.bottom + it.lineSpacing }
      ?.let { return it }
    return layouts.minByOrNull { abs(it.middle - y) }
  }

  fun staffWidth(canvasWidth: Int): Float =
    (canvasWidth - MARGIN_X * 2f).coerceAtLeast(1f)
}
