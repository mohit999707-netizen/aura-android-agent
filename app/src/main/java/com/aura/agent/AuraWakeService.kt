package com.aura.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat

class AuraWakeService : Service() {

    companion object {
        const val CHANNEL_ID = "aura_lock_screen_channel"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.aura.agent.ACTION_STOP"
        const val ACTION_PAUSE_MIC = "com.aura.agent.ACTION_PAUSE_MIC"
        const val ACTION_RESUME_MIC = "com.aura.agent.ACTION_RESUME_MIC"
        const val ACTION_OPEN_VOICE = "com.aura.agent.ACTION_OPEN_VOICE"

        private val WAKE_RE = Regex(
            "(?:hello|hey|hi|ok|okay|हेलो|हैलो|हे|ओके)\\s*(?:aura|ora|औरा|ओरा)|(?:^|\\s)(?:aura|औरा)(?:\\s|,|$)",
            RegexOption.IGNORE_CASE
        )

        @Volatile
        var isRunning: Boolean = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var micPaused = false
    private var destroyed = false

    private val restartRunnable = Runnable {
        if (!destroyed && !micPaused) startListeningLoop()
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraAgent::WakeWordLock")
        wakeLock?.setReferenceCounted(false)
        wakeLock?.acquire(10 * 60 * 1000L) // renewed periodically while active
        startAsForeground()
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AuraPrefs.setServiceEnabled(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_MIC -> {
                micPaused = true
                handler.removeCallbacks(restartRunnable)
                destroyRecognizer()
                return START_STICKY
            }
            ACTION_RESUME_MIC -> {
                micPaused = false
                scheduleRestart(400)
                return START_STICKY
            }
            ACTION_OPEN_VOICE -> {
                launchLockScreenOverlay(null)
                return START_STICKY
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildLockScreenNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else 0
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildLockScreenNotification(): Notification {
        val openVoiceIntent = Intent(this, LockScreenVoiceActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openVoicePi = PendingIntent.getActivity(
            this, 10, openVoiceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AuraWakeService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 11, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isHi = AuraPrefs.getLanguage(this) == "hi-IN"
        val title = if (isHi) "Aura चालू है — “Hello Aura” बोलें" else "Aura Active — Say “Hello Aura”"
        val content = if (isHi) "लॉक स्क्रीन से कॉल, मैसेज या सूर्यास्त के लिए टैप करें" else "Tap to call, message, or ask from lock screen"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aura_notif)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // Visible directly on Lock Screen!
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openVoicePi)
            .addAction(R.drawable.ic_aura_notif, if (isHi) "बोलें" else "Speak", openVoicePi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, if (isHi) "बंद करें" else "Stop", stopPi)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Aura Lock Screen Voice",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows Aura icon on lock screen and listens for Hello Aura"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun startListeningLoop() {
        if (destroyed || micPaused) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        destroyRecognizer()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    if (!destroyed && !micPaused) {
                        val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 500L
                        scheduleRestart(delay)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
                    var triggered = false
                    for (raw in matches) {
                        val m = WAKE_RE.find(raw)
                        if (m != null) {
                            triggered = true
                            val trailing = raw.substring(m.range.last + 1).trim(' ', ',', '.')
                            launchLockScreenOverlay(trailing.ifEmpty { null })
                            break
                        }
                    }
                    if (!triggered && !destroyed && !micPaused) {
                        scheduleRestart(300)
                    }
                }
            })
        }

        val lang = when (AuraPrefs.getLanguage(this)) {
            "en-IN" -> "en-IN"
            else -> "hi-IN"
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        try {
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            scheduleRestart(1000)
        }
    }

    private fun launchLockScreenOverlay(initialCommand: String?) {
        micPaused = true
        destroyRecognizer()

        // Wake up screen briefly
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        val screenWake = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "AuraAgent::ScreenWake"
        )
        screenWake.acquire(8_000L)

        val overlayIntent = Intent(this, LockScreenVoiceActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!initialCommand.isNullOrBlank()) {
                putExtra(LockScreenVoiceActivity.EXTRA_INITIAL_COMMAND, initialCommand)
            }
        }
        startActivity(overlayIntent)

        // Also fire full-screen notification for locked Android 10-15 reliability
        val pi = PendingIntent.getActivity(
            this, 20, overlayIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aura_notif)
            .setContentTitle("Aura")
            .setContentText(initialCommand ?: "Listening…")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIF_ID + 1, alert)
    }

    private fun scheduleRestart(delayMs: Long) {
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    override fun onDestroy() {
        destroyed = true
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
