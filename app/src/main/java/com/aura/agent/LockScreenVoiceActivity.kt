package com.aura.agent

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LockScreenVoiceActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_COMMAND = "extra_initial_command"
    }

    private lateinit var tvTitle: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var btnAction: Button
    private lateinit var btnCancel: Button
    private lateinit var btnListenAgain: Button

    private var recognizer: SpeechRecognizer? = null
    private lateinit var voice: AuraVoiceFeedback
    private val handler = Handler(Looper.getMainLooper())
    private var pendingAutoRun: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Allow showing cleanly over the phone lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        setContentView(R.layout.activity_lock_voice)

        tvTitle = findViewById(R.id.tvOverlayTitle)
        tvStatus = findViewById(R.id.tvOverlayStatus)
        tvTranscript = findViewById(R.id.tvOverlayTranscript)
        btnAction = findViewById(R.id.btnOverlayAction)
        btnCancel = findViewById(R.id.btnOverlayCancel)
        btnListenAgain = findViewById(R.id.btnOverlaySpeakAgain)

        voice = AuraVoiceFeedback(this)

        // Pause wake service mic while overlay actively listens
        sendServiceAction(AuraWakeService.ACTION_PAUSE_MIC)

        btnCancel.setOnClickListener {
            cancelPending()
            finish()
        }

        btnListenAgain.setOnClickListener {
            cancelPending()
            startCommandListening()
        }

        val initial = intent?.getStringExtra(EXTRA_INITIAL_COMMAND)
        if (!initial.isNullOrBlank()) {
            tvTranscript.text = "“$initial”"
            handleOutcome(CommandProcessor.process(this, initial))
        } else {
            startCommandListening()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        cancelPending()
        val initial = intent.getStringExtra(EXTRA_INITIAL_COMMAND)
        if (!initial.isNullOrBlank()) {
            tvTranscript.text = "“$initial”"
            handleOutcome(CommandProcessor.process(this, initial))
        } else {
            startCommandListening()
        }
    }

    private fun startCommandListening() {
        val isHi = AuraPrefs.getLanguage(this) == "hi-IN"
        tvTitle.text = if (isHi) "जी बोलिए…" else "Listening…"
        tvStatus.text = if (isHi) "कॉल, मैसेज या सूर्यास्त पूछें" else "Say Call, SMS, WhatsApp, or Sunset"
        btnAction.visibility = View.GONE

        destroyRecognizer()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!t.isNullOrBlank()) tvTranscript.text = "“$t”"
                }

                override fun onError(error: Int) {
                    tvTitle.text = if (isHi) "समझ नहीं पाया" else "Didn't catch that"
                    tvStatus.text = if (isHi) "फिर से बोलने के लिए टैप करें" else "Tap Speak Again to retry"
                }

                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!spoken.isNullOrBlank()) {
                        tvTranscript.text = "“$spoken”"
                        handleOutcome(CommandProcessor.process(this@LockScreenVoiceActivity, spoken))
                    }
                }
            })
        }

        val lang = if (AuraPrefs.getLanguage(this) == "en-IN") "en-IN" else "hi-IN"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer?.startListening(intent) }
    }

    private fun handleOutcome(outcome: AuraOutcome) {
        tvTitle.text = outcome.title
        tvStatus.text = outcome.speech
        voice.speak(outcome.speech, AuraPrefs.getLanguage(this) == "hi-IN")

        val direct = AuraPrefs.isDirectActionsEnabled(this)

        when (outcome) {
            is AuraOutcome.PendingCall -> {
                btnAction.visibility = View.VISIBLE
                btnAction.text = "Call ${outcome.contact.name}"
                btnAction.setOnClickListener {
                    cancelPending()
                    outcome.execute()
                    finish()
                }
                if (direct) {
                    val r = Runnable {
                        outcome.execute()
                        finish()
                    }
                    pendingAutoRun = r
                    handler.postDelayed(r, 2500L) // Brief window to cancel accidental call
                }
            }
            is AuraOutcome.PendingSms -> {
                btnAction.visibility = View.VISIBLE
                btnAction.text = if (outcome.isWhatsApp) "Open WhatsApp" else "Send SMS"
                btnAction.setOnClickListener {
                    cancelPending()
                    outcome.execute()
                    finish()
                }
                if (direct && !outcome.isWhatsApp) {
                    val r = Runnable {
                        outcome.execute()
                        finish()
                    }
                    pendingAutoRun = r
                    handler.postDelayed(r, 2500L)
                }
            }
            is AuraOutcome.Info -> {
                btnAction.visibility = View.GONE
            }
        }
    }

    private fun cancelPending() {
        pendingAutoRun?.let { handler.removeCallbacks(it) }
        pendingAutoRun = null
    }

    private fun sendServiceAction(action: String) {
        if (AuraWakeService.isRunning) {
            val i = Intent(this, AuraWakeService::class.java).apply { this.action = action }
            runCatching { ContextCompat.startForegroundService(this, i) }
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    override fun onDestroy() {
        cancelPending()
        destroyRecognizer()
        voice.shutdown()
        if (AuraPrefs.isServiceEnabled(this)) {
            sendServiceAction(AuraWakeService.ACTION_RESUME_MIC)
        }
        super.onDestroy()
    }
}
