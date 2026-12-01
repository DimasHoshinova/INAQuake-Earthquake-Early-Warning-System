package id.inaquake.eews.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import id.inaquake.eews.model.AlertLevel
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

object EewsAlertPlayer {
    private const val SAMPLE_RATE = 22050

    fun playAlert(context: Context, level: AlertLevel) {
        if (level == AlertLevel.NORMAL) return

        vibrateAlert(context, level)

        thread(start = true, isDaemon = true) {
            val tones = when (level) {
                AlertLevel.ADVISORY -> listOf(784.0 to 140, 1046.5 to 220)
                AlertLevel.WARNING -> listOf(
                    880.0 to 130, 660.0 to 130,
                    880.0 to 130, 660.0 to 130,
                    880.0 to 130, 660.0 to 130
                )
                AlertLevel.CRITICAL -> listOf(
                    987.77 to 120, 1318.51 to 120,
                    987.77 to 120, 1318.51 to 120,
                    987.77 to 120, 1318.51 to 120,
                    987.77 to 120, 1318.51 to 120
                )
                AlertLevel.NORMAL -> emptyList()
            }
            for ((freq, ms) in tones) {
                playSineTone(freq, ms)
            }
        }
    }

    private fun playSineTone(freqHz: Double, durationMs: Int) {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val buffer = ShortArray(count)
        for (i in 0 until count) {
            val env = when {
                i < 200 -> i / 200.0
                i > count - 200 -> (count - i) / 200.0
                else -> 1.0
            }
            val sample = sin(2.0 * PI * i * freqHz / SAMPLE_RATE) * Short.MAX_VALUE * 0.45 * env
            buffer[i] = sample.toInt().toShort()
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.write(buffer, 0, buffer.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 15)
        } catch (_: Exception) {
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun vibrateAlert(context: Context, level: AlertLevel) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        val pattern = when (level) {
            AlertLevel.ADVISORY -> longArrayOf(0, 180, 100, 180)
            AlertLevel.WARNING -> longArrayOf(0, 300, 150, 300, 150, 300)
            AlertLevel.CRITICAL -> longArrayOf(0, 450, 120, 450, 120, 450, 120, 450)
            AlertLevel.NORMAL -> return
        }
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}
