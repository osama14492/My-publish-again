package com.example.services

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.example.data.model.VoiceNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "VoiceRecorderManager"
private const val MAX_RECORDING_MS = 120_000L

/**
 * Records compact AAC voice ideas (audio/mp4) into cacheDir for direct multimodal submission
 * to Firebase AI Logic without overflowing payload limits.
 */
class VoiceRecorderManager(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L
    private var timerJob: Job? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun startRecording(scope: CoroutineScope): Result<Unit> = runCatching {
        stopPlayback()
        releaseRecorder()

        val target = File(context.cacheDir, "voice_idea_${System.currentTimeMillis()}.m4a")
        outputFile = target

        val newRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        newRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(16_000)
            setAudioEncodingBitRate(32_000)
            setOutputFile(target.absolutePath)
            prepare()
            start()
        }

        recorder = newRecorder
        startedAtMs = System.currentTimeMillis()
        _elapsedMs.value = 0L
        _isRecording.value = true

        timerJob?.cancel()
        timerJob = scope.launch(Dispatchers.Main) {
            while (isActive && _isRecording.value) {
                val elapsed = System.currentTimeMillis() - startedAtMs
                _elapsedMs.value = elapsed
                if (elapsed >= MAX_RECORDING_MS) {
                    stopRecording()
                    break
                }
                delay(200L)
            }
        }
    }.onFailure { e ->
        Log.e(TAG, "Failed starting voice recording", e)
        releaseRecorder()
        _isRecording.value = false
    }

    fun stopRecording(): VoiceNote? {
        timerJob?.cancel()
        timerJob = null
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        val file = outputFile
        var succeeded = false

        try {
            recorder?.stop()
            succeeded = true
        } catch (e: Exception) {
            Log.e(TAG, "Recorder stop error (recording might be too short)", e)
        } finally {
            releaseRecorder()
            _isRecording.value = false
        }

        return if (succeeded && file != null && file.exists() && file.length() > 0L) {
            VoiceNote(filePath = file.absolutePath, durationMs = duration)
        } else {
            file?.delete()
            outputFile = null
            null
        }
    }

    fun togglePlayback(voiceNote: VoiceNote) {
        if (_isPlaying.value) {
            stopPlayback()
            return
        }
        try {
            stopPlayback()
            val mp = MediaPlayer().apply {
                setDataSource(voiceNote.filePath)
                setOnCompletionListener {
                    stopPlayback()
                }
                prepare()
                start()
            }
            player = mp
            _isPlaying.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed playing voice note", e)
            stopPlayback()
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        _isPlaying.value = false
    }

    fun deleteVoiceFile(voiceNote: VoiceNote?) {
        stopPlayback()
        voiceNote?.filePath?.let { path ->
            runCatching { File(path).delete() }
        }
    }

    fun readAudioBytes(voiceNote: VoiceNote): ByteArray? = try {
        val f = File(voiceNote.filePath)
        if (f.exists() && f.length() in 1L..(10L * 1024L * 1024L)) f.readBytes() else null
    } catch (e: Exception) {
        Log.e(TAG, "Failed reading voice bytes", e)
        null
    }

    fun release() {
        timerJob?.cancel()
        timerJob = null
        releaseRecorder()
        stopPlayback()
    }

    private fun releaseRecorder() {
        try {
            recorder?.reset()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
    }
}
