package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.RecordingState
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
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.sqrt

class AudioRecordingService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var recordingJob: Job? = null
    private var timerJob: Job? = null

    private var audioRecord: AudioRecord? = null
    private var outputFile: File? = null
    private var isPaused = false

    companion object {
        const val CHANNEL_ID = "offline_recording_channel"
        const val NOTIFICATION_ID = 9021

        const val ACTION_START = "ACTION_START_RECORDING"
        const val ACTION_PAUSE = "ACTION_PAUSE_RECORDING"
        const val ACTION_RESUME = "ACTION_RESUME_RECORDING"
        const val ACTION_STOP = "ACTION_STOP_RECORDING"

        private val _recordingState = MutableStateFlow(RecordingState.IDLE)
        val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

        private val _recordingDurationMs = MutableStateFlow(0L)
        val recordingDurationMs: StateFlow<Long> = _recordingDurationMs.asStateFlow()

        private val _currentRmsDecibels = MutableStateFlow(0f)
        val currentRmsDecibels: StateFlow<Float> = _currentRmsDecibels.asStateFlow()

        private val _amplitudeWaveform = MutableStateFlow<List<Float>>(emptyList())
        val amplitudeWaveform: StateFlow<List<Float>> = _amplitudeWaveform.asStateFlow()

        private val _lastSavedAudioPath = MutableStateFlow<String?>(null)
        val lastSavedAudioPath: StateFlow<String?> = _lastSavedAudioPath.asStateFlow()

        fun startService(context: Context) {
            val intent = Intent(context, AudioRecordingService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pauseService(context: Context) {
            val intent = Intent(context, AudioRecordingService::class.java).apply {
                action = ACTION_PAUSE
            }
            context.startService(intent)
        }

        fun resumeService(context: Context) {
            val intent = Intent(context, AudioRecordingService::class.java).apply {
                action = ACTION_RESUME
            }
            context.startService(intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, AudioRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording()
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_STOP -> stopRecording()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live Voice Dictation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live audio recording status and background persistence"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingMain = PendingIntent.getActivity(
            this,
            0,
            mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AudioRecordingService::class.java).apply { action = ACTION_STOP }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Offline Live Dictation Active")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(pendingMain)
            .addAction(android.R.drawable.ic_media_pause, "Stop", pendingStop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun startRecording() {
        try {
            val sampleRate = 16000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
            val bufferSize = minBufferSize.coerceAtLeast(4096)

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                _recordingState.value = RecordingState.IDLE
                stopSelf()
                return
            }

            audioRecord?.startRecording()
            _recordingState.value = RecordingState.RECORDING
            _recordingDurationMs.value = 0L
            _amplitudeWaveform.value = emptyList()
            isPaused = false

            // Output file for saved audio (WAV)
            val recordingsDir = File(filesDir, "recordings").apply { mkdirs() }
            val rawFile = File(recordingsDir, "temp_rec_${System.currentTimeMillis()}.raw")
            outputFile = rawFile

            startForeground(NOTIFICATION_ID, buildNotification("Recording in background... 00:00"))

            // Timer Loop
            timerJob = serviceScope.launch {
                val startTime = System.currentTimeMillis()
                while (isActive && _recordingState.value == RecordingState.RECORDING) {
                    delay(100)
                    if (!isPaused) {
                        val elapsed = _recordingDurationMs.value + 100
                        _recordingDurationMs.value = elapsed
                        val seconds = (elapsed / 1000) % 60
                        val minutes = (elapsed / (1000 * 60)) % 60
                        val formatted = String.format("%02d:%02d", minutes, seconds)
                        val manager = getSystemService(NotificationManager::class.java)
                        manager?.notify(NOTIFICATION_ID, buildNotification("Recording in progress ($formatted)"))
                    }
                }
            }

            // Audio Buffer Read & Waveform Calculation
            recordingJob = serviceScope.launch {
                val buffer = ShortArray(bufferSize / 2)
                val fos = FileOutputStream(rawFile)
                val waveHistory = mutableListOf<Float>()

                try {
                    while (isActive && _recordingState.value != RecordingState.IDLE) {
                        if (!isPaused) {
                            val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                            if (read > 0) {
                                // Write byte stream
                                for (i in 0 until read) {
                                    val shortVal = buffer[i].toInt()
                                    fos.write(shortVal and 0xFF)
                                    fos.write((shortVal shr 8) and 0xFF)
                                }

                                // Calculate RMS amplitude & Decibels
                                var sumSquares = 0.0
                                for (i in 0 until read) {
                                    sumSquares += buffer[i] * buffer[i]
                                }
                                val rms = sqrt(sumSquares / read)
                                val normalizedAmp = (rms / 32767.0).coerceIn(0.0, 1.0).toFloat()
                                val decibels = (20 * Math.log10(rms.coerceAtLeast(1.0))).toFloat()

                                _currentRmsDecibels.value = decibels

                                waveHistory.add(normalizedAmp)
                                if (waveHistory.size > 40) {
                                    waveHistory.removeAt(0)
                                }
                                _amplitudeWaveform.value = waveHistory.toList()
                            }
                        } else {
                            delay(50)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    try {
                        fos.close()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

        } catch (e: SecurityException) {
            e.printStackTrace()
            _recordingState.value = RecordingState.IDLE
            stopSelf()
        } catch (e: Exception) {
            e.printStackTrace()
            _recordingState.value = RecordingState.IDLE
            stopSelf()
        }
    }

    private fun pauseRecording() {
        isPaused = true
        _recordingState.value = RecordingState.PAUSED
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification("Dictation paused"))
    }

    private fun resumeRecording() {
        isPaused = false
        _recordingState.value = RecordingState.RECORDING
    }

    private fun stopRecording() {
        _recordingState.value = RecordingState.PROCESSING
        timerJob?.cancel()
        recordingJob?.cancel()

        try {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Convert RAW PCM to WAV file
        serviceScope.launch {
            outputFile?.let { raw ->
                if (raw.exists() && raw.length() > 0) {
                    val wavFile = File(raw.parentFile, "rec_${System.currentTimeMillis()}.wav")
                    convertRawToWav(raw, wavFile, 16000, 1, 16)
                    raw.delete()
                    _lastSavedAudioPath.value = wavFile.absolutePath
                }
            }
            _recordingState.value = RecordingState.IDLE
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun convertRawToWav(rawFile: File, wavFile: File, sampleRate: Int, channels: Int, bitsPerSample: Int) {
        val rawSize = rawFile.length()
        val headerSize = 44
        val totalDataLen = rawSize + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8

        val rawBytes = rawFile.readBytes()
        val wavOut = FileOutputStream(wavFile)

        // Write WAV Header
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0 // subchunk1 size
        header[20] = 1; header[21] = 0 // AudioFormat 1 = PCM
        header[22] = channels.toByte(); header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = ((channels * bitsPerSample) / 8).toByte(); header[33] = 0 // block align
        header[34] = bitsPerSample.toByte(); header[35] = 0
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        header[40] = (rawSize and 0xff).toByte()
        header[41] = ((rawSize shr 8) and 0xff).toByte()
        header[42] = ((rawSize shr 16) and 0xff).toByte()
        header[43] = ((rawSize shr 24) and 0xff).toByte()

        wavOut.write(header)
        wavOut.write(rawBytes)
        wavOut.close()
    }

    override fun onDestroy() {
        super.onDestroy()
        timerJob?.cancel()
        recordingJob?.cancel()
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        _recordingState.value = RecordingState.IDLE
    }
}
