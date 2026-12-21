package com.mus_ed.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import com.mus_ed.model.Note
import com.mus_ed.model.NoteDuration
import com.mus_ed.model.Pitch
import com.mus_ed.model.Stroke
import com.mus_ed.model.StaffLayout
import com.mus_ed.model.StaffLayouts
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class TfliteNoteRecognizer(context: Context) : AutoCloseable {
  private val interpreter: Interpreter?

  init {
    interpreter = loadModel(context)
  }

  val isModelLoaded: Boolean get() = interpreter != null

  override fun close() {
    interpreter?.close()
  }

  suspend fun recognize(
    stroke: Stroke,
    layouts: List<StaffLayout>,
    canvasWidth: Float
  ): Note? {
    val interpreter = interpreter ?: return null
    return try {
      val image = rasterize(stroke)
      val input = floatBuffer(image)
      val output = Array(1) { FloatArray(18) }
      interpreter.run(input, output)
      parseOutput(output[0], stroke, layouts, canvasWidth)
    } catch (t: Throwable) {
      Log.w(TAG, "TensorFlow Lite inference failed", t)
      null
    }
  }

  private fun parseOutput(
    output: FloatArray,
    stroke: Stroke,
    layouts: List<StaffLayout>,
    canvasWidth: Float
  ): Note? {
    if (output.size < 18 || stroke.points.isEmpty()) return null

    val pitchScores = output.copyOfRange(0, 12)
    val durationScores = output.copyOfRange(12, 17)
    val stemScore = output[17]

    val pitchClass = pitchScores.indices.maxByOrNull { pitchScores[it] } ?: return null
    val durationIndex = durationScores.indices.maxByOrNull { durationScores[it] } ?: return null
    val stemUp = stemScore >= 0f

    val centroid = stroke.centroid
    val layout = StaffLayouts.staffForY(layouts, centroid.y) ?: return null

    var bestMidi = 60
    var bestDistance = Float.MAX_VALUE
    for (octave in 2..7) {
      val midi = 12 * (octave + 1) + pitchClass
      if (midi !in 48..84) continue
      val distance = abs(StaffLayouts.yForMidi(layout, midi) - centroid.y)
      if (distance < bestDistance) {
        bestDistance = distance
        bestMidi = midi
      }
    }

    val duration = when (durationIndex) {
      0 -> NoteDuration.WHOLE
      1 -> NoteDuration.HALF
      2 -> NoteDuration.QUARTER
      3 -> NoteDuration.EIGHTH
      else -> NoteDuration.SIXTEENTH
    }
    val midi = bestMidi.coerceIn(StaffLayouts.MIN_MIDI, StaffLayouts.MAX_MIDI)
    val startBeat = startBeatFor(centroid.x, canvasWidth)
    val finalStemUp = stemUp || midi <= 71

    return Note(
      id = 0L,
      staffIndex = layout.index,
      x = centroid.x,
      y = StaffLayouts.yForMidi(layout, midi),
      startBeat = startBeat,
      pitch = Pitch(midi),
      duration = duration,
      stemUp = finalStemUp,
      weight = 1f
    )
  }

  private fun startBeatFor(x: Float, canvasWidth: Float): Float {
    val width = StaffLayouts.staffWidth(canvasWidth.toInt())
    if (width <= 0f) return 0f
    val raw = (((x - StaffLayouts.MARGIN_X) / width) * 8f).coerceIn(0f, 8f)
    return (raw * 4f).roundToInt() / 4f
  }

  private fun rasterize(stroke: Stroke): FloatArray {
    val size = 128
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)

    val points = stroke.points
    if (points.isNotEmpty()) {
      val minX = points.minOf { it.x }
      val maxX = points.maxOf { it.x }
      val minY = points.minOf { it.y }
      val maxY = points.maxOf { it.y }
      val bboxWidth = max(maxX - minX, 1f)
      val bboxHeight = max(maxY - minY, 1f)
      val scale = (size * 0.82f) / max(bboxWidth, bboxHeight)
      val offsetX = (size - (maxX - minX) * scale) / 2f - minX * scale
      val offsetY = (size - (maxY - minY) * scale) / 2f - minY * scale

      val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
      }

      if (points.size == 1) {
        val point = points[0]
        canvas.drawCircle(
          point.x * scale + offsetX,
          point.y * scale + offsetY,
          4f,
          paint
        )
      } else {
        val path = Path()
        path.moveTo(points[0].x * scale + offsetX, points[0].y * scale + offsetY)
        for (i in 1 until points.size) {
          val point = points[i]
          path.lineTo(point.x * scale + offsetX, point.y * scale + offsetY)
        }
        canvas.drawPath(path, paint)
      }
    }

    val pixels = IntArray(size * size)
    bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
    val image = FloatArray(size * size)
    for (i in pixels.indices) {
      val red = (pixels[i] shr 16) and 0xFF
      image[i] = (255 - red) / 255f
    }
    bitmap.recycle()
    return image
  }

  private fun floatBuffer(values: FloatArray): ByteBuffer {
    val buffer = ByteBuffer.allocateDirect(values.size * 4)
    buffer.order(ByteOrder.nativeOrder())
    buffer.asFloatBuffer().put(values)
    buffer.rewind()
    return buffer
  }

  private fun loadModel(context: Context): Interpreter? {
    return try {
      val bytes = context.assets.open("note_model.tflite").use { input ->
        input.readBytes()
      }
      val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
      model.put(bytes)
      model.rewind()

      val interpreter = Interpreter(model, Interpreter.Options().apply { setNumThreads(2) })
      val inputShape = interpreter.getInputTensor(0).shape()
      val outputShape = interpreter.getOutputTensor(0).shape()
      val valid = inputShape.toList() == listOf(1, 128, 128, 1) &&
        outputShape.toList() == listOf(1, 18)

      if (valid) {
        interpreter
      } else {
        interpreter.close()
        null
      }
    } catch (t: Throwable) {
      Log.i(TAG, "No compatible TensorFlow Lite model found; using fallback recognizer")
      null
    }
  }

  companion object {
    private const val TAG = "MusEdTFLite"
  }
}
