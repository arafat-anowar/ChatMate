package com.veylco.chatmate.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import com.veylco.chatmate.config.AppConfig
import java.io.File

/**
 * Records voice messages to a temporary M4A/AAC file inside cacheDir/camera/
 * (which is wiped on lock) and returns the bytes for immediate Tink encryption.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Result<Unit> = runCatching {
        cancel()
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        outputFile = file
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mediaRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(48_000)
            setAudioSamplingRate(44_100)
            setMaxDuration(MAX_VOICE_DURATION_MS)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
        startedAtMs = System.currentTimeMillis()
    }

    fun stop(): Result<PreparedMedia> = runCatching {
        val durationMs = (System.currentTimeMillis() - startedAtMs)
            .coerceIn(300L, MAX_VOICE_DURATION_MS.toLong())
        val r = recorder ?: error("Not recording.")
        val file = outputFile ?: error("Missing recording file.")
        recorder = null
        outputFile = null
        runCatching { r.stop() }
        r.release()
        val bytes = file.readBytes()
        runCatching { file.delete() }
        require(bytes.isNotEmpty()) { "Voice recording is empty." }
        require(bytes.size <= AppConfig.MAX_MEDIA_BYTES) {
            "Voice message exceeds the 25 MB limit."
        }
        PreparedMedia(
            bytes = bytes,
            fileName = "voice_${System.currentTimeMillis()}.m4a",
            mimeType = "audio/mp4",
            durationMs = durationMs
        )
    }

    fun cancel() {
        recorder?.let { r ->
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        recorder = null
        outputFile?.let { runCatching { it.delete() } }
        outputFile = null
    }

    companion object {
        const val MAX_VOICE_DURATION_MS = 5 * 60 * 1000 // 5-minute cap
        const val MAX_VOICE_DURATION_SEC = 300
    }
}
