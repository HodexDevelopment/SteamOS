package com.hodex.steamos

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class DeckAudio(private val context: Context) {

    private val prefs = context.getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)

    fun vibrate(durationMs: Long = 14L, amplitude: Int = 75) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    fun playBoot() {
        vibrate(28L, 110)
        if (!playCustomUri("custom_sound_boot")) {
            playChord(listOf(220.0, 277.18, 329.63, 440.0, 659.25), 950)
        }
    }

    fun playNav() {
        vibrate(10L, 65)
        if (!playCustomUri("custom_sound_nav")) {
            playTone(620.0, 42, 0.25)
        }
    }

    fun playDrawer() {
        vibrate(16L, 80)
        if (!playCustomUri("custom_sound_drawer")) {
            playSweep(320.0, 580.0, 110)
        }
    }

    fun playLaunch() {
        vibrate(35L, 140)
        if (!playCustomUri("custom_sound_launch")) {
            playChord(listOf(329.63, 440.0, 659.25, 880.0), 420)
        }
    }

    private fun playCustomUri(key: String): Boolean {
        val uriStr = prefs.getString(key, null) ?: return false
        return try {
            val mp = MediaPlayer()
            mp.setDataSource(context, Uri.parse(uriStr))
            mp.setOnCompletionListener { it.release() }
            mp.prepare()
            mp.start()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun playTone(freq: Double, durationMs: Int, volume: Double = 0.3) {
        thread {
            try {
                val sampleRate = 24000
                val numSamples = (durationMs * sampleRate) / 1000
                val buffer = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val env = exp(-t * 45.0)
                    val sample = sin(2.0 * PI * freq * t) * env * volume
                    buffer[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                writePcm(buffer, sampleRate)
            } catch (_: Exception) {}
        }
    }

    private fun playSweep(startFreq: Double, endFreq: Double, durationMs: Int) {
        thread {
            try {
                val sampleRate = 24000
                val numSamples = (durationMs * sampleRate) / 1000
                val buffer = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val progress = i.toDouble() / numSamples
                    val freq = startFreq + (endFreq - startFreq) * progress
                    val t = i.toDouble() / sampleRate
                    val env = sin(PI * progress) * 0.25
                    val sample = sin(2.0 * PI * freq * t) * env
                    buffer[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                writePcm(buffer, sampleRate)
            } catch (_: Exception) {}
        }
    }

    private fun playChord(freqs: List<Double>, durationMs: Int) {
        thread {
            try {
                val sampleRate = 24000
                val numSamples = (durationMs * sampleRate) / 1000
                val buffer = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val attack = (t / 0.04).coerceAtMost(1.0)
                    val decay = exp(-t * 3.2)
                    var sum = 0.0
                    for (f in freqs) {
                        sum += sin(2.0 * PI * f * t)
                    }
                    val sample = (sum / freqs.size) * attack * decay * 0.35
                    buffer[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                writePcm(buffer, sampleRate)
            } catch (_: Exception) {}
        }
    }

    private fun writePcm(buffer: ShortArray, sampleRate: Int) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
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
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(buffer, 0, buffer.size)
        track.play()
        Thread.sleep((buffer.size * 1000L / sampleRate) + 40L)
        track.release()
    }
}
