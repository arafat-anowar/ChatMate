package com.veylco.chatmate.desktop.media

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.concurrent.thread

data class RecordedVoice(val wavBytes: ByteArray, val durationMs: Long)

/**
 * JVM built-in microphone voice recorder producing compact mono 16 kHz PCM WAV bytes.
 */
class DesktopVoiceRecorder {
    private val format = AudioFormat(16_000f, 16, 1, true, false)
    private var line: TargetDataLine? = null
    private var buffer = ByteArrayOutputStream()
    private var recording = false
    private var startedAtMs = 0L

    fun start(): Result<Unit> = runCatching {
        cancel()
        val info = DataLine.Info(TargetDataLine::class.java, format)
        require(AudioSystem.isLineSupported(info)) { "No microphone available on this PC." }
        val target = (AudioSystem.getLine(info) as TargetDataLine).apply {
            open(format)
            start()
        }
        line = target
        buffer = ByteArrayOutputStream()
        recording = true
        startedAtMs = System.currentTimeMillis()
        thread(isDaemon = true, name = "ChatMate-Mic") {
            val chunk = ByteArray(4096)
            while (recording) {
                val read = target.read(chunk, 0, chunk.size)
                if (read > 0) buffer.write(chunk, 0, read)
            }
        }
    }

    fun stop(): Result<RecordedVoice> = runCatching {
        val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(300L)
        recording = false
        line?.let {
            runCatching { it.stop() }
            runCatching { it.close() }
        }
        line = null
        val pcm = buffer.toByteArray()
        require(pcm.isNotEmpty()) { "Voice recording is empty." }
        val bais = ByteArrayInputStream(pcm)
        val ais = AudioInputStream(bais, format, (pcm.size / format.frameSize).toLong())
        val out = ByteArrayOutputStream()
        AudioSystem.write(ais, AudioFileFormat.Type.WAVE, out)
        RecordedVoice(out.toByteArray(), durationMs)
    }

    fun cancel() {
        recording = false
        line?.let {
            runCatching { it.stop() }
            runCatching { it.close() }
        }
        line = null
        buffer.reset()
    }
}
