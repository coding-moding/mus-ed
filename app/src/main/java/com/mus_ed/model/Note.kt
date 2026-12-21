package com.mus_ed.model

import androidx.compose.ui.geometry.Offset

enum class NoteDuration(val beats: Float, val xmlType: String) {
  WHOLE(4f, "whole"),
  HALF(2f, "half"),
  QUARTER(1f, "quarter"),
  EIGHTH(0.5f, "eighth"),
  SIXTEENTH(0.25f, "16th");

  companion object {
    fun fromBeats(beats: Float): NoteDuration {
      return entries.firstOrNull { it.beats == beats } ?: QUARTER
    }
  }
}

data class Pitch(val midi: Int) {
  fun pitchName(): String {
    val names = arrayOf("C", "C", "D", "D", "E", "F", "F", "G", "G", "A", "A", "B")
    return names[((midi % 12) + 12) % 12] + octave()
  }

  fun octave(): Int = midi / 12 - 1

  fun step(): String {
    val names = arrayOf("C", "C", "D", "D", "E", "F", "F", "G", "G", "A", "A", "B")
    return names[((midi % 12) + 12) % 12]
  }

  fun alter(): Int {
    return when (((midi % 12) + 12) % 12) {
      1, 3, 6, 8, 10 -> 1
      else -> 0
    }
  }
}

data class Note(
  val id: Long,
  val staffIndex: Int,
  val x: Float,
  val y: Float,
  val startBeat: Float,
  val pitch: Pitch,
  val duration: NoteDuration,
  val stemUp: Boolean,
  val weight: Float = 1f
)

data class Stroke(
  val id: Long,
  val points: List<Offset>
) {
  val centroid: Offset
    get() {
      if (points.isEmpty()) return Offset.Zero
      var sumX = 0f
      var sumY = 0f
      points.forEach {
        sumX += it.x
        sumY += it.y
      }
      return Offset(sumX / points.size, sumY / points.size)
    }
}
