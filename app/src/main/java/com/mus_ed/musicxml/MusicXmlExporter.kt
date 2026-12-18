package com.mus_ed.musicxml

import com.mus_ed.model.Note
import com.mus_ed.model.NoteDuration
import com.mus_ed.model.Pitch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

object MusicXmlExporter {
  private const val DIVISIONS = 4
  private const val BEATS_PER_MEASURE = 4f
  private const val EPS = 0.001f

  private data class Segment(
    val startBeat: Float,
    val durationBeats: Float,
    val note: Note?
  )

  fun export(notes: List<Note>, staffCount: Int): String {
    val builder = StringBuilder()
    builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    builder.append(
      "<!DOCTYPE score-partwise PUBLIC \"-//Recordare//DTD MusicXML 4.0 Partwise//EN\" ",
      "\"http://www.musicxml.org/dtds/partwise.dtd\">\n"
    )
    builder.append("<score-partwise version=\"4.0\">\n")
    builder.append("  <part-list>\n")
    for (staff in 0 until staffCount) {
      builder.append("    <score-part id=\"P").append(staff + 1).append("\">\n")
      builder.append("      <part-name>Staff ").append(staff + 1).append("</part-name>\n")
      builder.append("    </score-part>\n")
    }
    builder.append("  </part-list>\n")

    for (staff in 0 until staffCount) {
      builder.append("  <part id=\"P").append(staff + 1).append("\">\n")
      val staffNotes = notes.filter { it.staffIndex == staff }.sortedBy { it.startBeat }
      appendPart(builder, staffNotes)
      builder.append("  </part>\n")
    }

    builder.append("</score-partwise>\n")
    return builder.toString()
  }

  private fun appendPart(builder: StringBuilder, notes: List<Note>) {
    val segments = buildSegments(notes)
    val noteSegments = segments.filter { it.note != null }.groupBy { it.note!!.id }
    val counts = noteSegments.mapValues { _, segmentsForNote -> segmentsForNote.size }
    val firstStarts = noteSegments.mapValues { _, segmentsForNote ->
      segmentsForNote.minOf { it.startBeat }
    }
    val lastEnds = noteSegments.mapValues { _, segmentsForNote ->
      segmentsForNote.maxOf { it.startBeat + it.durationBeats }
    }
    val lastEnd = segments.maxOfOrNull { it.startBeat + it.durationBeats } ?: 4f
    val measureCount = ceil(lastEnd / BEATS_PER_MEASURE).toInt().coerceAtLeast(1)

    for (measureIndex in 0 until measureCount) {
      val measureStart = measureIndex * BEATS_PER_MEASURE
      val measureEnd = measureStart + BEATS_PER_MEASURE
      val measureEvents = segments.filter {
        it.startBeat >= measureStart - EPS && it.startBeat < measureEnd - EPS
      }
      var total = 0f
      measureEvents.forEach { total += it.durationBeats }
      val events = if (total < BEATS_PER_MEASURE - EPS) {
        measureEvents + Segment(measureStart + total, BEATS_PER_MEASURE - total, null)
      } else {
        measureEvents
      }

      builder.append("    <measure number=\"").append(measureIndex + 1).append("\">\n")
      if (measureIndex == 0) appendAttributes(builder)
      events.forEach { event ->
        appendEvent(builder, event, counts, firstStarts, lastEnds)
      }
      if (measureIndex == measureCount - 1) {
        builder.append(
          "      <barline location=\"right\"><bar-style>light-heavy</bar-style></barline>\n"
        )
      }
      builder.append("    </measure>\n")
    }
  }

  private fun appendAttributes(builder: StringBuilder) {
    builder.append("      <attributes>\n")
    builder.append("        <divisions>").append(DIVISIONS).append("</divisions>\n")
    builder.append("        <key><fifths>0</fifths></key>\n")
    builder.append("        <time><beats>4</beats><beat-type>4</beat-type></time>\n")
    builder.append("        <clef><sign>G</sign><line>2</line></clef>\n")
    builder.append("      </attributes>\n")
  }

  private fun appendEvent(
    builder: StringBuilder,
    event: Segment,
    counts: Map<Long, Int>,
    firstStarts: Map<Long, Float>,
    lastEnds: Map<Long, Float>
  ) {
    val note = event.note
    val segmentCount = note?.let { counts[it.id] ?: 1 } ?: 1
    val tieStart = note != null && segmentCount > 1 && event.startBeat <= (firstStarts[note.id] ?: event.startBeat) + EPS
    val tieStop = note != null && segmentCount > 1 &&
      (event.startBeat + event.durationBeats) >= (lastEnds[note.id] ?: event.startBeat + event.durationBeats) - EPS

    builder.append("      <note>\n")
    if (note == null) {
      builder.append("        <rest/>\n")
    } else {
      builder.append("        ")
      appendPitch(builder, note.pitch)
      builder.append("\n")
    }
    builder.append("        <duration>")
      .append(kotlin.math.round(event.durationBeats * DIVISIONS).toInt())
      .append("</duration>\n")
    if (tieStart) builder.append("        <tie type=\"start\"/>\n")
    if (tieStop) builder.append("        <tie type=\"stop\"/>\n")
    builder.append("        <type>").append(xmlType(event.durationBeats)).append("</type>\n")
    if (note != null && note.duration != NoteDuration.WHOLE) {
      builder.append("        <stem>").append(if (note.stemUp) "up" else "down").append("</stem>\n")
    }
    if (tieStart || tieStop) {
      builder.append("        <notations>\n")
      if (tieStart) builder.append("          <tied type=\"start\"/>\n")
      if (tieStop) builder.append("          <tied type=\"stop\"/>\n")
      builder.append("        </notations>\n")
    }
    builder.append("      </note>\n")
  }

  private fun appendPitch(builder: StringBuilder, pitch: Pitch) {
    builder.append("<pitch><step>").append(pitch.step()).append("</step>")
    val alter = pitch.alter()
    if (alter != 0) builder.append("<alter>").append(alter).append("</alter>")
    builder.append("<octave>").append(pitch.octave()).append("</octave></pitch>")
  }

  private fun xmlType(durationBeats: Float): String {
    return when {
      close(durationBeats, 4f) -> "whole"
      close(durationBeats, 2f) -> "half"
      close(durationBeats, 1f) -> "quarter"
      close(durationBeats, 0.5f) -> "eighth"
      else -> "16th"
    }
  }

  private fun close(a: Float, b: Float): Boolean = abs(a - b) < EPS

  private fun buildSegments(notes: List<Note>): List<Segment> {
    if (notes.isEmpty()) return listOf(Segment(0f, BEATS_PER_MEASURE, null))

    val sorted = notes.sortedBy { it.startBeat }
    val result = mutableListOf<Segment>()
    var cursor = 0f
    for (note in sorted) {
      val start = quantize(note.startBeat)
      if (start > cursor + EPS) {
        result.addAll(splitSpan(cursor, start - cursor, null))
        cursor = start
      }
      val effectiveStart = if (start > cursor) start else cursor
      result.addAll(splitSpan(effectiveStart, note.duration.beats, note))
      cursor = effectiveStart + note.duration.beats
    }

    val target = ceil(cursor / BEATS_PER_MEASURE) * BEATS_PER_MEASURE
    if (target > cursor + EPS) {
      result.addAll(splitSpan(cursor, target - cursor, null))
    }
    return result
  }

  private fun splitSpan(
    startBeat: Float,
    durationBeats: Float,
    note: Note?
  ): List<Segment> {
    val standards = floatArrayOf(4f, 2f, 1f, 0.5f, 0.25f)
    val segments = mutableListOf<Segment>()
    var cursor = quantize(startBeat)
    val end = cursor + quantize(durationBeats)
    while (cursor < end - EPS) {
      val nextBoundary = (floor(cursor / BEATS_PER_MEASURE) + 1f) * BEATS_PER_MEASURE
      val available = min(end, nextBoundary) - cursor
      val chosen = standards.lastOrNull { it <= available + EPS } ?: 0.25f
      val piece = min(chosen, end - cursor)
      segments.add(Segment(cursor, piece, note))
      cursor += piece
    }
    return segments
  }

  private fun quantize(value: Float): Float =
    (value * 4f).roundToInt() / 4f
}
