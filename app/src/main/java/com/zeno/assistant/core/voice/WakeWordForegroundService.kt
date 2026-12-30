package com.zeno.assistant.core.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zeno.assistant.MainActivity
import com.zeno.assistant.R
import com.zeno.assistant.ZenoApp
import com.zeno.assistant.ZenoAssistantActivity
import com.zeno.assistant.core.common.PowerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Phase 4: Hands-free "Hey ZENO" Foreground Service.
 *
 * Uses a low-CPU 16 kHz PCM RMS Voice Activity Detection (VAD) gate so audio is only
 * checked when real speech energy is present, respects TTS playback (echo suppression),
 * and honors the user's Smart Power Profile:
 * - BALANCED: pauses while screen is off (unless charging)
 * - ALWAYS_ON: holds a partial wake lock for screen-off listening (requires One UI unrestricted battery)
 * - MANUAL: service stays stopped
 */
class WakeWordForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var vadJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isScreenOn = true
    private var recognitionInFlight = false
    private var lastTriggerMs = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> isScreenOn = true
                Intent.ACTION_SCREEN_OFF -> isScreenOn = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenOn = pm?.isInteractive ?: true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TRIGGER_NOW -> {
                launchAssistantOverlay()
                return START_STICKY
            }
        }

        val notif = buildNotification("Listening for \"Hey ZENO\"…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        _isRunning.value = true
        _statusText.value = "Active · Waiting for \"Hey ZENO\""
        startVadLoop()
        return START_STICKY
    }

    private fun startVadLoop() {
        vadJob?.cancel()
        vadJob = serviceScope.launch {
            val app = application as ZenoApp
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            var audioRecord: AudioRecord? = null
            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            } catch (_: SecurityException) {
                _statusText.value = "Microphone permission required"
                stopSelf()
                return@launch
            }

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                _statusText.value = "Microphone busy or unavailable"
                audioRecord.release()
                stopSelf()
                return@launch
            }

            val buffer = ShortArray(1600) // ~100ms frame
            audioRecord.startRecording()

            try {
                var speechFrames = 0
                while (isActive) {
                    val settings = app.container.preferences.getSnapshot()
                    if (settings.powerProfile == PowerProfile.MANUAL) {
                        _statusText.value = "Paused (Manual power profile)"
                        releaseWakeLock()
                        delay(800)
                        continue
                    }

                    val snap = app.container.inspector.snapshot()
                    val allowListen = settings.powerProfile == PowerProfile.ALWAYS_ON ||
                        isScreenOn || snap.isCharging

                    if (settings.powerProfile == PowerProfile.ALWAYS_ON) {
                        acquireWakeLock()
                    } else {
                        releaseWakeLock()
                    }

                    // Suppress self-trigger while ZENO TTS, overlay, or active recognition is running
                    if (!allowListen || assistantListening || app.container.tts.isSpeaking.value || recognitionInFlight) {
                        speechFrames = 0
                        delay(250)
                        continue
                    }

                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read <= 0) {
                        delay(100)
                        continue
                    }

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = buffer[i].toDouble()
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read)
                    val threshold = 1800.0 - (settings.wakeWordSensitivity * 1100.0)

                    if (rms > threshold) {
                        speechFrames++
                        if (speechFrames >= 3 && System.currentTimeMillis() - lastTriggerMs > 3500L) {
                            speechFrames = 0
                            verifyWakePhrase(app)
                        }
                    } else {
                        speechFrames = 0
                    }
                }
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
                releaseWakeLock()
            }
        }
    }

    private fun verifyWakePhrase(app: ZenoApp) {
        recognitionInFlight = true
        _statusText.value = "Checking wake phrase…"
        mainHandler.post {
            app.container.stt.startListening("en-IN") { event ->
                when (event) {
                    is SttEvent.Final -> {
                        val heard = event.text.lowercase()
                        val matched = WAKE_PHRASES.any { heard.contains(it) }
                        if (matched) {
                            lastTriggerMs = System.currentTimeMillis()
                            _statusText.value = "Wake phrase detected!"
                            vibrateAck()
                            launchAssistantOverlay()
                        } else {
                            _statusText.value = "Active · Waiting for \"Hey ZENO\""
                        }
                        recognitionInFlight = false
                    }
                    is SttEvent.Error, SttEvent.Stopped -> {
                        _statusText.value = "Active · Waiting for \"Hey ZENO\""
                        recognitionInFlight = false
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun vibrateAck() {
        runCatching {
            val effect = VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(effect)
            }
        }
    }

    private fun launchAssistantOverlay() {
        val intent = Intent(this, ZenoAssistantActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ZenoAssistantActivity.EXTRA_AUTO_LISTEN, true)
        }
        runCatching { startActivity(intent) }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zeno:wakeword").apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L) // Safety cap: re-acquired dynamically while active
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, WakeWordForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val askIntent = PendingIntent.getService(
            this, 2,
            Intent(this, WakeWordForegroundService::class.java).setAction(ACTION_TRIGGER_NOW),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_zeno_tile)
            .setContentTitle("ZENO Wake Word")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Ask ZENO", askIntent)
            .addAction(0, "Pause", stopIntent)
            .build()
    }

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ZENO Wake Word Listener",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps \"Hey ZENO\" hands-free activation ready."
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        _isRunning.value = false
        _statusText.value = "Paused"
        vadJob?.cancel()
        releaseWakeLock()
        runCatching { unregisterReceiver(screenReceiver) }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "zeno_wakeword"
        private const val NOTIFICATION_ID = 4401
        const val ACTION_STOP = "com.zeno.assistant.WAKEWORD_STOP"
        const val ACTION_TRIGGER_NOW = "com.zeno.assistant.WAKEWORD_TRIGGER"

        private val WAKE_PHRASES = listOf(
            "hey zeno", "hi zeno", "ok zeno", "okay zeno", "zeno", "xeno", "geno", "സീനോ"
        )

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _statusText = MutableStateFlow("Paused")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        @Volatile
        private var assistantListening: Boolean = false

        fun setAssistantListening(active: Boolean) {
            assistantListening = active
        }

        fun start(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordForegroundService::class.java))
        }
    }
}
