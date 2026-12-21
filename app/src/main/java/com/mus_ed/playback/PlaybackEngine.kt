package com.mus_ed.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.mus_ed.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

class PlaybackEngine {
  private var track: AudioTrack? = null
  private var playing = false
  private var paused = false

  val isPlaying: Boolean get() = playing
  val isPaused: Boolean get() = paused

  suspend fun play(notes: List<Note>, tempoBpm: Int) {
    stop()
    if (notes.isEmpty()) {
      playing = false
      paused = false
      return
    }
    val audio = withContext(Dispatchers.Default) { render(notes, tempoBpm) }
    withContext(Dispatchers.Main) { start(audio) }
  }

  fun pause() {
    val current = track ?: return
    current.pause()
    playing = false
    paused = true
  }

  fun resume() {
    val current = track ?: return
    current.play()
    playing = true
    paused = false
  }

  fun stop() {
    track?.stop()
    track?.release()
    track = null
    playing = false
    paused = false
  }

  private fun start(audio: ShortArray) {
    val sampleRate = 44100
    val minBuffer = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT
    )
    val bufferSize = maxOf(minBuffer, audio.size * 2)
    val newTrack = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_GAME)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setSampleRate(sampleRate)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build()
      )
      .setBufferSizeInBytes(bufferSize)
      .setTransferMode(AudioTrack.MODE_STATIC)
      .build()

    val written = newTrack.write(audio, 0, audio.size)
    if (written < 0) {
      newTrack.release()
      return
    }
    newTrack.play()
    track = newTrack
    playing = true
    paused = false
  }

  private fun render(notes: List<Note>, tempoBpm: Int): ShortArray {
    val safeTempo = tempoBpm.coerceIn(1, 400)
    val secondsPerBeat = 60f / safeTempo.toFloat()
    val endBeat = notes.maxOfOrNull { it.startBeat + it.duration.beats } ?: 0f
    val durationSeconds = (endBeat * secondsPerBeat + 0.4f).coerceAtLeast(0.25f)
    val sampleRate = 44100
    val sampleRateF = sampleRate.toFloat()
    val totalSamples = (durationSeconds * sampleRateF).toInt()
    val buffer = ShortArray(totalSamples)

    for (note in notes) {
      val startSample = (note.startBeat * secondsPerBeat * sampleRateF).toInt()
      val noteSamples = (note.duration.beats * secondsPerBeat * sampleRateF).toInt()
      if (noteSamples <= 0) continue
      val semitones = (note.pitch.midi - 69).toFloat() / 12f
      val frequency = 440f * 2f.pow(semitones)

      for (i in 0 until noteSamples) {
        val index = startSample + i
        if (index < 0 || index >= totalSamples) continue
        val progress = i.toFloat() / noteSamples.toFloat()
        val envelope = envelope(progress)
        val value = sin(PI * 2f * frequency * i.toFloat() / sampleRateF) * 0.22f * envelope
        val mixed = buffer[index].toInt() + value.toInt()
        buffer[index] = mixed.coerceIn(-32768, 32767).toShort()
      }
    }
    return buffer
  }

  private fun envelope(progress: Float): Float {
    if (progress <= 0f || progress >= 1f) return 0f
    val attack = 0.01f
    val release = 0.08f
    return when {
      progress < attack -> progress / attack
      progress > 1f - release -> (1f - progress) / release
      else -> 0.8f
    }
  }
}
