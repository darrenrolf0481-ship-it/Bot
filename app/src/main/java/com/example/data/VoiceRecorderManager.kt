package com.example.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ln
import kotlin.math.max

private const val TAG = "VoiceRecorderManager"
private const val MIN_RECORDING_DURATION_MS = 350L
private const val MAX_AUDIO_BYTES = 18 * 1024 * 1024 // Stay safely below 20MB inline limit

data class RecordedAudio(
    val bytes: ByteArray,
    val mimeType: String,
    val durationMs: Long,
)

sealed interface VoiceRecordingResult {
    data class Success(val audio: RecordedAudio) : VoiceRecordingResult
    data class TooShort(val message: String) : VoiceRecordingResult
    data class Error(val message: String) : VoiceRecordingResult
}

/**
 * Manages local microphone audio capture into a temporary cache M4A (AAC) file
 * and immediately deletes the file after reading bytes for transcription.
 */
class VoiceRecorderManager(private val appContext: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun startRecording(): Result<Unit> {
        cancel()
        return runCatching {
            val tempFile = File.createTempFile("grokbot_voice_", ".m4a", appContext.cacheDir)
            val mediaRecorder = createMediaRecorder(appContext).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(64_000)
                setOutputFile(tempFile.absolutePath)
                prepare()
                start()
            }
            outputFile = tempFile
            recorder = mediaRecorder
            startedAtMs = System.currentTimeMillis()
        }.onFailure { error ->
            Log.e(TAG, "Failed to start microphone recording", error)
            cancel()
        }
    }

    /**
     * Reads the current microphone level normalized to [0f, 1f] using a logarithmic scale
     * so quiet speech and loud peaks both animate smoothly.
     */
    fun readNormalizedAmplitude(): Float {
        val activeRecorder = recorder ?: return 0f
        return try {
            val raw = activeRecorder.maxAmplitude.coerceAtLeast(0)
            if (raw <= 120) {
                0f
            } else {
                // MediaRecorder.maxAmplitude ranges 0..32767
                val logScaled = (ln(raw.toDouble()) - ln(120.0)) / (ln(32767.0) - ln(120.0))
                logScaled.toFloat().coerceIn(0f, 1f)
            }
        } catch (_: Exception) {
            0f
        }
    }

    suspend fun stopAndReadAudio(): VoiceRecordingResult = withContext(Dispatchers.IO) {
        val activeRecorder = recorder ?: return@withContext VoiceRecordingResult.Error(
            "No active recording found.",
        )
        val file = outputFile
        val elapsedMs = max(0L, System.currentTimeMillis() - startedAtMs)

        recorder = null
        outputFile = null
        startedAtMs = 0L

        var stopFailed = false
        try {
            activeRecorder.stop()
        } catch (e: RuntimeException) {
            // MediaRecorder throws RuntimeException if stopped immediately before audio frames arrive
            Log.w(TAG, "MediaRecorder.stop() failed (likely very short recording)", e)
            stopFailed = true
        } finally {
            runCatching { activeRecorder.reset() }
            runCatching { activeRecorder.release() }
        }

        if (stopFailed || elapsedMs < MIN_RECORDING_DURATION_MS) {
            runCatching { file?.delete() }
            return@withContext VoiceRecordingResult.TooShort(
                "Recording was too short. Hold or speak for at least a second.",
            )
        }

        if (file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            return@withContext VoiceRecordingResult.Error(
                "Could not capture audio from the microphone.",
            )
        }

        return@withContext try {
            if (file.length() > MAX_AUDIO_BYTES) {
                VoiceRecordingResult.Error("Voice recording exceeded the maximum size limit.")
            } else {
                val bytes = file.readBytes()
                if (bytes.isEmpty()) {
                    VoiceRecordingResult.Error("Recorded audio was empty. Please try again.")
                } else {
                    VoiceRecordingResult.Success(
                        RecordedAudio(
                            bytes = bytes,
                            mimeType = "audio/mp4",
                            durationMs = elapsedMs,
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading recorded audio file", e)
            VoiceRecordingResult.Error("Could not read recorded audio.")
        } finally {
            runCatching { file.delete() }
        }
    }

    fun cancel() {
        val activeRecorder = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        startedAtMs = 0L

        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.reset() }
            runCatching { activeRecorder.release() }
        }
        runCatching { file?.delete() }
    }

    @Suppress("DEPRECATION")
    private fun createMediaRecorder(context: Context): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
    }
}
