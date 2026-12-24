package com.arjunaenterprises.arjuna

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.Executors

/**
 * A voice session, Joyride-style: start it, talk, Arjuna works on screen
 * with a pointer, tap Stop anytime. No session time limit.
 * which is what free brains can honestly do — no fake "realtime" claim.
 */
class SessionService : Service() {

    companion object {
        const val ACTION_START = "com.arjunaenterprises.arjuna.START"
        const val ACTION_STOP = "com.arjunaenterprises.arjuna.STOP"
        const val ACTION_COMMAND = "com.arjunaenterprises.arjuna.COMMAND"
        const val ACTION_WAKE = "com.arjunaenterprises.arjuna.WAKE"
        const val ACTION_TEST = "com.arjunaenterprises.arjuna.TEST"

        /** Diagnostics self-test: listen once, show exactly heard/error. */
        fun startTest(ctx: Context) {
            ctx.startForegroundService(
                Intent(ctx, SessionService::class.java).setAction(ACTION_TEST)
            )
        }

        fun startWakeWord(ctx: Context) {
            ctx.startForegroundService(
                Intent(ctx, SessionService::class.java)
                    .setAction(ACTION_WAKE)
            )
        }

        /** Toggle OFF: stop wake listening (active session untouched). */
        fun stopWakeWord(ctx: Context) {
            val inst = instance
            if (inst != null && inst.wakeMode) {
                inst.shutdown("Wake word band kar diya. " +
                    "\"Arjuna\" sunna OFF hai.")
            }
        }

        @Volatile var wakeArmed = false
            private set
        const val EXTRA_COMMAND = "command"
        private const val SESSION_LIMIT_MS = 10 * 60 * 1000L
        private const val MAX_CLOUD_STEPS = 8

        @Volatile var isRunning = false
            private set
        @Volatile var statusText = "Session band hai."
            private set
        @Volatile var instance: SessionService? = null
            private set

        /** MainActivity registers here to refresh its UI. */
        @Volatile var statusListener: ((String, Boolean) -> Unit)? = null

        fun start(ctx: Context, command: String? = null) {
            val intent = Intent(ctx, SessionService::class.java).apply {
                action = if (command.isNullOrBlank()) ACTION_START else ACTION_COMMAND
                if (!command.isNullOrBlank()) putExtra(EXTRA_COMMAND, command)
            }
            ctx.startForegroundService(intent)
        }

        /** Barge-in: cancel current work/speech, listen immediately. */
        fun interrupt() {
            instance?.interruptCurrent()
        }

        fun stop(ctx: Context) {
            instance?.shutdown("Session band kar diya.")
                ?: try {
                    ctx.startService(
                        Intent(ctx, SessionService::class.java).setAction(ACTION_STOP)
                    )
                } catch (e: Exception) { /* not running */ }
        }

        internal fun publish(status: String, running: Boolean) {
            statusText = status
            isRunning = running
            statusListener?.invoke(status, running)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newCachedThreadPool()
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @Volatile private var busy = false
    @Volatile private var listening = false
    @Volatile private var stopRequested = false
    @Volatile private var generation = 0
    @Volatile private var bargeMode = false
    @Volatile private var lastSpoken = ""
    private var partialText = ""
    private var partialRunnable: Runnable? = null
    private var speculativeHandled = false
    private var speakCompletion: (() -> Unit)? = null
    private var speakCompletionDone = true
    private var torchOn = false
    @Volatile private var audioTrack: android.media.AudioTrack? = null
    private val ttsCache = HashMap<String, ByteArray>()
    private var errorStreak = 0
    private var lastEarconAt = 0L
    @Volatile private var commandStartedAt = 0L
    @Volatile private var lastCommand = ""
    @Volatile private var wakeMode = false
        set(value) { field = value; wakeArmed = value }
    // Wake-started sessions fall back to wake listening after this
    // idle window (extended by every command). Manual mic sessions
    // never fall back.
    @Volatile private var activeUntilMs = 0L
    @Volatile private var manualSession = false
    @Volatile private var lastWakeAtMs = 0L
    private var useOnDeviceRecognizer = false
    private var listenWatchdog: Runnable? = null
    // V23 serialized recognizer state machine. Every recognizer
    // instance gets a generation; callbacks from a cancelled/destroyed
    // engine are STALE and ignored — previously they set listening=false
    // and cancelled the NEW session, which was the on/off death loop.
    @Volatile private var recognizerGen = 0
    @Volatile private var testMode = false
    @Volatile private var hardErrorStreak = 0
    @Volatile private var sessionLanguage: String? = null
    @Volatile private var queuedCommand: String? = null
    private var pendingStart: Runnable? = null
    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private var ownBubble: android.view.View? = null
    private var ownBubbleText: android.widget.TextView? = null

    /**
     * Overlay orb owned by the session itself. Before, the bubble
     * only existed inside the accessibility service, so with
     * Arjun Controls off there was no overlay at all.
     */
    fun showOwnBubble(status: String) {
        if (!Prefs.floatingOrb(this)) return
        if (!android.provider.Settings.canDrawOverlays(this)) return
        main.post {
            try {
                if (ownBubble == null) {
                    val density = resources.displayMetrics.density
                    val row = android.widget.LinearLayout(this).apply {
                        orientation = android.widget.LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(
                            (10 * density).toInt(), (8 * density).toInt(),
                            (14 * density).toInt(), (8 * density).toInt()
                        )
                        background = android.graphics.drawable.GradientDrawable()
                            .apply {
                                cornerRadius = 28 * density
                                setColor(0xE61A1033.toInt())
                                setStroke(
                                    (1 * density).toInt(), 0xFF7C4DFF.toInt()
                                )
                            }
                    }
                    val orb = android.widget.ImageView(this).apply {
                        setImageResource(R.drawable.glass_orb)
                        layoutParams = android.widget.LinearLayout.LayoutParams(
                            (40 * density).toInt(), (40 * density).toInt()
                        )
                        scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                        clipToOutline = true
                        outlineProvider =
                            object : android.view.ViewOutlineProvider() {
                                override fun getOutline(
                                    view: android.view.View,
                                    outline: android.graphics.Outline
                                ) {
                                    outline.setOval(
                                        0, 0, view.width, view.height
                                    )
                                }
                            }
                    }
                    ownBubbleText = android.widget.TextView(this).apply {
                        setTextColor(0xFFFFFFFF.toInt())
                        textSize = 13f
                        maxLines = 2
                        setPadding((8 * density).toInt(), 0, 0, 0)
                        layoutParams = android.widget.LinearLayout.LayoutParams(
                            (180 * density).toInt(),
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                    row.addView(orb)
                    row.addView(ownBubbleText)
                    row.setOnClickListener { interruptCurrent() }
                    row.setOnLongClickListener {
                        shutdown("Session band kar diya.")
                        true
                    }
                    val params = android.view.WindowManager.LayoutParams(
                        android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                        android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                        android.view.WindowManager.LayoutParams
                            .TYPE_APPLICATION_OVERLAY,
                        android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = android.view.Gravity.TOP or
                            android.view.Gravity.START
                        x = (16 * density).toInt()
                        y = (90 * density).toInt()
                    }
                    var downX = 0f; var downY = 0f
                    var startX = 0; var startY = 0
                    row.setOnTouchListener { _, event ->
                        when (event.action) {
                            android.view.MotionEvent.ACTION_DOWN -> {
                                downX = event.rawX; downY = event.rawY
                                startX = params.x; startY = params.y
                                false
                            }
                            android.view.MotionEvent.ACTION_MOVE -> {
                                params.x = startX +
                                    (event.rawX - downX).toInt()
                                params.y = startY +
                                    (event.rawY - downY).toInt()
                                try {
                                    (getSystemService(WINDOW_SERVICE)
                                        as android.view.WindowManager)
                                        .updateViewLayout(row, params)
                                } catch (e: Exception) { /* gone */ }
                                true
                            }
                            else -> false
                        }
                    }
                    (getSystemService(WINDOW_SERVICE)
                        as android.view.WindowManager).addView(row, params)
                    ownBubble = row
                }
                ownBubbleText?.text = status
            } catch (e: Exception) { /* overlay refused */ }
        }
    }

    fun hideOwnBubble() {
        main.post {
            try {
                ownBubble?.let {
                    (getSystemService(WINDOW_SERVICE)
                        as android.view.WindowManager).removeView(it)
                }
            } catch (e: Exception) { /* already gone */ }
            ownBubble = null
            ownBubbleText = null
        }
    }

    private val autoStop = Runnable {
        shutdown("10 minute ho gaye, session band kar diya. Phir start kar sakte ho.")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        try {
            val pm = getSystemService(android.os.PowerManager::class.java)
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "ArjunAssistant:wake"
            )
            wl.acquire(10_000)
        } catch (e: Exception) { /* screen wake optional */ }
        createChannel()
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val lang = Prefs.language(this)
                val result = tts?.setLanguage(Locale.forLanguageTag(lang))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("en", "IN"))
                }
                applyVoiceSettings()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { finishSpeaking() }
            @Deprecated("deprecated")
            override fun onError(id: String?) { finishSpeaking() }
        })
        createRecognizer()
    }

    /**
     * (Re)create the recognizer. Prefers the on-device engine when
     * the phone has one (faster, offline); falls back to the standard
     * engine after repeated errors.
     */
    private fun createRecognizer() {
        val gen = ++recognizerGen
        try { recognizer?.destroy() } catch (e: Exception) { /* ignore */ }
        recognizer = null
        listening = false
        try {
            useOnDeviceRecognizer = false
            recognizer = if (SpeechRecognizer.isRecognitionAvailable(this)) {
                SpeechRecognizer.createSpeechRecognizer(this)
            } else {
                null
            }
            recognizer?.setRecognitionListener(makeListener(gen))
            if (recognizer == null) {
                Diag.record(this, "error",
                    "SpeechRecognizer available NAHI hai is phone par")
            }
        } catch (e: Exception) {
            recognizer = null
            Diag.record(this, "error",
                "Recognizer create fail: ${e.message}")
        }
    }

    /** Cancel current engine and recreate so no stale callback lives. */
    private fun resetRecognizer() {
        Diag.restartCount++
        createRecognizer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown("Session band kar diya.")
                return START_NOT_STICKY
            }
            ACTION_TEST -> {
                testMode = true
                manualSession = true
                wakeMode = false
                busy = false
                beginForeground("Test sunna chal raha hai…")
                publish("🧪 TEST: 5 second mein bolo \"YouTube kholo\"", true)
                showBubbleBoth("🧪 TEST sun raha hoon… bolo")
                resetRecognizer()
                scheduleStart(450)
            }
            ACTION_WAKE -> {
                testMode = false
                if (!Prefs.wakeWordEnabled(this)) {
                    shutdown("Wake word OFF hai.")
                    return START_NOT_STICKY
                }
                enterWakeMode()
            }
            ACTION_COMMAND -> {
                testMode = false
                manualSession = true
                wakeMode = false
                beginForeground()
                val command = intent.getStringExtra(EXTRA_COMMAND)?.trim().orEmpty()
                if (command.isNotEmpty()) runCommand(command)
                else greetAndListen()
            }
            else -> {
                testMode = false
                manualSession = true
                wakeMode = false
                beginForeground()
                greetAndListen()
            }
        }
        return START_NOT_STICKY
    }

    private fun beginForeground(
        notificationText: String = "Sun raha hoon… Stop ke liye tap karo."
    ) {
        stopRequested = false
        Diag.load(this)
        publish("Session chalu hai. Boliye…", true)
        val notification = buildNotification(notificationText)
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(7, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(7, notification)
            }
        } catch (e: Exception) {
            // Android 14: microphone FGS without mic permission throws.
            // Previously this crashed the service silently = "not working".
            Diag.record(this, "error",
                "Foreground service start fail: ${e.javaClass.simpleName} " +
                    "${e.message} — mic permission check karo")
            try { startForeground(7, notification) }
            catch (e2: Exception) {
                publish("⚠️ Mic permission band hai. SETUP step 1 se " +
                    "allow karo, phir mic dabao.", true)
            }
        }
        try {
            if (wakeLock?.isHeld != true) {
                val pm = getSystemService(
                    android.os.PowerManager::class.java)
                wakeLock = pm.newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK,
                    "arjuna:session").apply {
                    setReferenceCounted(false); acquire()
                }
            }
        } catch (e: Exception) { /* wakelock optional */ }
        // No session time limit — free and unlimited. The user stops
        // it; battery is the only honest limit.
        main.removeCallbacks(autoStop)
        CloudBrain.warmUp(this)
        if (!wakeMode) showBubbleBoth("🏹 Arjuna sun raha hai…")
    }

    /** Clearest available voice + user's rate/pitch — more audible. */
    fun applyVoiceSettings() {
        val engine = tts ?: return
        try {
            engine.setSpeechRate(Prefs.voiceRate(this))
            engine.setPitch(Prefs.voicePitch(this))
            val lang = Prefs.language(this).substringBefore("-")
            val best = engine.voices
                ?.filter {
                    it.locale.language == lang &&
                        !it.isNetworkConnectionRequired
                }
                ?.maxByOrNull { it.quality }
            if (best != null) engine.voice = best
        } catch (e: Exception) { /* default voice is fine */ }
    }

    private fun earcon(done: Boolean) {
        if (!Prefs.earcons(this)) return
        try {
            val tone = android.media.ToneGenerator(
                android.media.AudioManager.STREAM_MUSIC, 45
            )
            tone.startTone(
                if (done) android.media.ToneGenerator.TONE_PROP_ACK
                else android.media.ToneGenerator.TONE_PROP_BEEP,
                90
            )
            main.postDelayed({ tone.release() }, 220)
        } catch (e: Exception) { /* silent is fine */ }
    }

    /**
     * Wake phrase matching (V22). Primary: just "Arjuna".
     * Also accepted: "Arjun", "Hey Arjun(a)", "Ok Arjuna",
     * recognizer variants (arjun a, arjoona, arjoon...) and
     * Devanagari अर्जुना / अर्जुन via Normalize.
     * The wake word must be at the START of what was heard —
     * mentioning "Arjuna" mid-conversation must not trigger.
     * Returns the command spoken after the wake word ("" if none),
     * or null if this is not a wake phrase.
     */
    private fun wakeRemainder(text: String): String? {
        var t = Normalize.devanagariToRoman(text.lowercase())
            .replace(Regex("[,।.!?]+"), " ")
            .replace(Regex("\\s+"), " ").trim()
        // Split-word recognizer variants: "arjun a" = Arjuna.
        t = t.replace(Regex("^arjun a( |$)"), "arjuna$1")
            .replace(Regex("^arjoon a( |$)"), "arjuna$1")
        val m = Regex(
            "^(hey |ok |hello )?" +
                "(arjuna|arjun|arjoona|arjoon|arjune|arjunah)( |$)(.*)$"
        ).find(t) ?: return null
        return m.groupValues[4].trim()
    }

    private fun isExactWake(text: String): Boolean =
        wakeRemainder(text) == ""

    private fun enterWakeMode() {
        wakeMode = true
        manualSession = false
        beginForeground(
            "Bolo \"Arjuna\" — main jaag jaunga. Stop ke liye tap karo."
        )
        publish("👂 Bolo: \"Arjuna\" — main sun raha hoon…", true)
        showBubbleBoth("👂 Bolo: Arjuna")
        startListening()
    }

    /** After idle in a wake-started session, arm wake listening. */
    private fun maybeReturnToWake(): Boolean {
        if (manualSession || wakeMode || busy || stopRequested) {
            return false
        }
        if (!Prefs.wakeWordEnabled(this)) return false
        if (System.currentTimeMillis() < activeUntilMs) return false
        wakeMode = true
        publish("👂 Bolo: \"Arjuna\" — main sun raha hoon…", true)
        showBubbleBoth("👂 Bolo: Arjuna")
        try {
            getSystemService(NotificationManager::class.java).notify(
                7, buildNotification(
                    "Bolo \"Arjuna\" — main jaag jaunga. " +
                        "Stop ke liye tap karo."
                )
            )
        } catch (e: Exception) { /* notification optional */ }
        scheduleStart(400)
        return true
    }

    private fun onWakeWord(remainder: String) {
        val now = System.currentTimeMillis()
        // Cooldown must NEVER swallow a real command (V22 bug).
        val inCooldown = now - lastWakeAtMs < 1500
        lastWakeAtMs = now
        if (inCooldown && remainder.isEmpty() && !wakeMode) {
            scheduleStart(250); return
        }
        wakeMode = false
        manualSession = false
        activeUntilMs = now + 45_000
        resetRecognizer()
        earcon(done = true)
        try {
            getSystemService(android.os.Vibrator::class.java)?.vibrate(
                android.os.VibrationEffect.createOneShot(
                    45, android.os.VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } catch (e: Exception) { /* ignore */ }
        publish("🎙️ Haan Misal, bolo…", true)
        showBubbleBoth("🎙️ Haan, bolo…")
        // One breath: "Arjuna, YouTube kholo" runs at once.
        if (remainder.isNotEmpty()) {
            main.postDelayed({ runCommand(remainder) }, 200)
        } else {
            scheduleStart(350)
        }
    }

    private fun showBubbleBoth(status: String) {
        showOwnBubble(status)
        ArjunaControlsService.instance?.showBubble(status)
    }

    private fun greetAndListen() {
        speak("Bolo Misal, main sun raha hoon.") { startListening() }
    }

    // ---------- voice in ----------

    /**
     * V23 listener factory: callbacks carry the recognizer generation.
     * A cancelled/destroyed engine's late onError/onResults are stale
     * and ignored — they used to kill the fresh session (death loop).
     */
    private fun makeListener(gen: Int) = object : RecognitionListener {
        private fun stale() = gen != recognizerGen
        override fun onReadyForSpeech(params: Bundle?) {
            if (stale()) return
            hardErrorStreak = 0
            Diag.listenState = if (wakeMode) "wake sun raha" else "sun raha"
            armListenWatchdog()
            val now = System.currentTimeMillis()
            if (now - lastEarconAt > 8000 && !wakeMode) {
                lastEarconAt = now
                earcon(done = false)
            }
            if (testMode) {
                publish("🧪 TEST sun raha hoon… bolo \"YouTube kholo\"", true)
            } else if (wakeMode) {
                publish("👂 Bolo: \"Arjuna\" — main sun raha hoon…", true)
                showBubbleBoth("👂 Bolo: Arjuna")
            } else {
                publish("🎙️ Sun raha hoon…", true)
                showBubbleBoth("🎙️ Sun raha hoon… bolo")
            }
        }
        override fun onBeginningOfSpeech() {
            if (stale()) return
            armListenWatchdog()
        }
        override fun onRmsChanged(rmsdB: Float) {
            if (stale()) return
            ArjunaControlsService.voiceAmplitude =
                ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partial: Bundle?) {
            if (stale()) return
            armListenWatchdog()
            val text = partial
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim()
            if (text.isNullOrBlank() || speculativeHandled) return
            Diag.lastHeard = text
            if (testMode) {
                publish("🧪 Suna (partial): \"$text\"", true)
                return
            }
            if (wakeMode) {
                if (isExactWake(text)) onWakeWord("")
                return
            }
            publish("🎙️ $text", true)
            showBubbleBoth("🎙️ $text")
            if (bargeMode) {
                val lower = text.lowercase()
                if (lower in listOf("stop", "ruko", "band karo", "ruk jao")) {
                    interruptCurrent()
                }
                return
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onResults(results: Bundle?) {
            if (stale()) return
            listening = false
            Diag.listenState = "result aaya"
            listenWatchdog?.let { main.removeCallbacks(it) }
            if (speculativeHandled) {
                speculativeHandled = false
                return
            }
            val alternatives = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }?.filter { it.isNotEmpty() }
                .orEmpty()
            val text = alternatives.firstOrNull {
                FastPath.parse(it) != null ||
                    OfflineBrain.parse(it, allowBareApp = false)
                        .type != "ask"
            } ?: alternatives.firstOrNull().orEmpty()
            if (text.isNotEmpty()) {
                Diag.record(this@SessionService, "heard", text)
            }
            if (testMode) {
                testMode = false
                Diag.record(this@SessionService, "result",
                    "TEST suna: \"$text\"")
                publish(
                    if (text.isEmpty()) {
                        "🧪 TEST RESULT: kuch sunaai nahi diya. " +
                            "Diagnostics screenshot bhejo."
                    } else {
                        "🧪 TEST RESULT suna: \"$text\" — mic kaam " +
                            "kar raha hai. Ab mic dabakar command bolo."
                    }, true)
                showBubbleBoth("🧪 Suna: \"$text\"")
                return
            }
            if (wakeMode) {
                val scores = results?.getFloatArray(
                    SpeechRecognizer.CONFIDENCE_SCORES
                )
                var remainder: String? = null
                for ((i, alt) in alternatives.withIndex()) {
                    val conf = scores?.getOrNull(i) ?: -1f
                    if (conf in 0f..0.25f) continue
                    remainder = wakeRemainder(alt)
                    if (remainder != null) break
                }
                // In wake mode a clear command WITHOUT wake word is
                // still obeyed if it parses as a real command — the
                // gate must never eat Misal's words.
                if (remainder == null && text.isNotEmpty() &&
                    (FastPath.parse(text) != null ||
                        OfflineBrain.parse(text, allowBareApp = false)
                            .type != "ask")) {
                    wakeMode = false
                    manualSession = false
                    activeUntilMs = System.currentTimeMillis() + 45_000
                    runCommand(text)
                    return
                }
                if (remainder != null) {
                    onWakeWord(remainder)
                } else {
                    scheduleStart(500)
                }
                return
            }
            if (!bargeMode && isExactWake(text)) {
                activeUntilMs = System.currentTimeMillis() + 45_000
                publish("🎙️ Haan Misal, bolo…", true)
                showBubbleBoth("🎙️ Haan, bolo…")
                scheduleStart(300)
                return
            }
            if (bargeMode) {
                handleBargeResult(text)
                return
            }
            if (text.isEmpty()) {
                resumeListeningSoon()
            } else {
                runCommand(text)
            }
        }
        override fun onError(error: Int) {
            if (stale()) return
            listening = false
            listenWatchdog?.let { main.removeCallbacks(it) }
            if (speculativeHandled) {
                speculativeHandled = false
                return
            }
            if (stopRequested) return
            val meaning = Diag.errorMeaning(error)
            // Normal silence/no-match is not an "error" for diag.
            if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                Diag.record(this@SessionService, "error",
                    "$meaning | mode=" +
                        (if (wakeMode) "wake" else "session") +
                        " lang=" + Diag.languageUsed)
            }
            Diag.listenState = "error: $meaning"
            if (testMode) {
                testMode = false
                publish("🧪 TEST FAIL: $meaning — Diagnostics " +
                    "screenshot bhejo.", true)
                showBubbleBoth("🧪 Test fail: $meaning")
                return
            }
            if (bargeMode) {
                if (busy) main.postDelayed({ startBargeListening() }, 700)
                return
            }
            if (busy) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    publish("⚠️ Mic permission band hai. SETUP step 1 " +
                        "se allow karo, phir mic dabao.", true)
                    showBubbleBoth("⚠️ Mic permission band")
                    // Do not loop, do not die silently: stay visible.
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    // Cycle language, never ping-pong the saved pref.
                    val cur = sessionLanguage
                        ?: Prefs.language(this@SessionService)
                    sessionLanguage = when {
                        cur.startsWith("en-IN") -> "hi-IN"
                        cur.startsWith("hi") -> "en-US"
                        else -> "en-IN"
                    }
                    publish("Language $sessionLanguage se sun raha " +
                        "hoon…", true)
                    resetRecognizer()
                    scheduleStart(600)
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (!wakeMode && maybeReturnToWake()) return
                    scheduleStart(if (wakeMode) 600 else 400)
                }
                else -> {
                    // BUSY/CLIENT/AUDIO/NETWORK/SERVER: engine is
                    // stuck — recreate it, back off, NEVER give up.
                    hardErrorStreak++
                    resetRecognizer()
                    val delay = (700L * hardErrorStreak)
                        .coerceAtMost(5000L)
                    if (hardErrorStreak >= 3) {
                        publish("⚠️ Sunne mein dikkat: $meaning — " +
                            "phir try kar raha hoon…", true)
                        showBubbleBoth("⚠️ $meaning")
                    }
                    scheduleStart(delay)
                }
            }
        }
    }

    /** Single serialized restart: only one pending start ever. */
    private fun scheduleStart(delayMs: Long) {
        pendingStart?.let { main.removeCallbacks(it) }
        val r = Runnable {
            pendingStart = null
            if (!stopRequested && !busy) startListening()
        }
        pendingStart = r
        main.postDelayed(r, delayMs)
    }

    private fun startListening() {
        if (stopRequested || busy) return
        bargeMode = false
        if (listening) return
        startListeningInternal()
    }

    private fun startListeningInternal() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { startListeningInternal() }
            return
        }
        if (stopRequested || listening) return
        if (checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Diag.record(this, "error",
                "Mic permission GRANTED nahi hai")
            publish(
                "⚠️ Microphone permission band hai. SETUP step 1 " +
                    "se allow karo.", true
            )
            return
        }
        if (recognizer == null) createRecognizer()
        val rec = recognizer
        if (rec == null) {
            publish(
                "⚠️ Is phone par voice recognition nahi mila. " +
                    "Google app update karo ya command type karo.", true
            )
            return
        }
        listening = true
        Diag.listenState = "start ho raha"
        armListenWatchdog()
        try {
            val lang = sessionLanguage ?: Prefs.language(this)
            Diag.languageUsed = lang
            val intent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang
                )
                putExtra(
                    RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE,
                    false
                )
                putExtra(
                    "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES",
                    arrayOf("en-IN", "hi-IN", "mr-IN")
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                // V22 silence cuts (450/300ms) chopped Hinglish
                // mid-sentence -> NO_MATCH. Give real pauses room.
                putExtra(
                    RecognizerIntent
                        .EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    1100L
                )
                putExtra(
                    RecognizerIntent
                        .EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    800L
                )
                putExtra(
                    RecognizerIntent
                        .EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                    500L
                )
            }
            rec.startListening(intent)
        } catch (e: Exception) {
            listening = false
            Diag.record(this, "error",
                "startListening fail: ${e.javaClass.simpleName} ${e.message}")
            resetRecognizer()
            scheduleStart(900)
        }
    }

    /**
     * If the engine goes silent without any callback, restart it.
     * Re-armed on ready/beginning/partial so long speech is not cut.
     */
    private fun armListenWatchdog() {
        listenWatchdog?.let { main.removeCallbacks(it) }
        val watchdog = Runnable {
            if (listening && !busy && !stopRequested) {
                Diag.record(this, "error",
                    "Watchdog: 15s koi callback nahi, engine restart")
                if (testMode) {
                    testMode = false
                    listening = false
                    publish("🧪 TEST FAIL: 15 second koi jawab nahi " +
                        "engine se. Diagnostics screenshot bhejo.", true)
                    resetRecognizer()
                    return@Runnable
                }
                resetRecognizer()
                scheduleStart(500)
            }
        }
        listenWatchdog = watchdog
        main.postDelayed(watchdog, 15000)
    }

    private fun resumeListeningSoon() {
        if (stopRequested || busy) return
        bargeMode = false
        scheduleStart(300)
    }

    private fun startBargeListening() {
        if (stopRequested || listening) return
        bargeMode = true
        startListeningInternal()
    }

    private fun handleBargeResult(text: String) {
        if (!busy) {
            bargeMode = false
            if (text.isNotEmpty()) runCommand(text)
            else resumeListeningSoon()
            return
        }
        if (text.isEmpty()) {
            if (busy && !stopRequested) {
                main.postDelayed({ startBargeListening() }, 400)
            }
            return
        }
        val lower = text.lowercase().trim()
        // Ignore Arjuna's own voice echoing back.
        val spoken = lastSpoken.lowercase()
        if (spoken.isNotEmpty() && spoken.contains(lower.take(24))) {
            if (busy) main.postDelayed({ startBargeListening() }, 400)
            return
        }
        if (lower in listOf("stop", "ruko", "band karo", "ruk jao",
                "stop karo", "chup")) {
            interruptCurrent()
            return
        }
        // A real new command supersedes the current task immediately.
        if (FastPath.parse(text) != null ||
            OfflineBrain.parse(text, allowBareApp = false).type != "ask" ||
            text.split(" ").size >= 4) {
            interruptCurrent(runNext = text)
            return
        }
        if (busy) main.postDelayed({ startBargeListening() }, 400)
    }

    fun interruptCurrent(runNext: String? = null) {
        generation++
        busy = false
        bargeMode = false
        speakCompletion = null
        speakCompletionDone = true
        try { tts?.stop() } catch (e: Exception) { /* ignore */ }
        try {
            audioTrack?.pause(); audioTrack?.flush()
            audioTrack?.stop(); audioTrack?.release()
        } catch (e: Exception) { /* ignore */ }
        audioTrack = null
        resetRecognizer()
        ArjunaControlsService.voiceAmplitude = 0f
        if (runNext != null) {
            main.post { runCommand(runNext) }
        } else {
            publish("🎙️ Ruk gaya. Bolo…", true)
            showBubbleBoth("🎙️ Ruk gaya. Bolo…")
            scheduleStart(400)
        }
    }

    // ---------- voice out ----------

    /** Runs the speak-completion callback exactly once. */
    private fun finishSpeaking() {
        main.post {
            if (speakCompletionDone) return@post
            speakCompletionDone = true
            val callback = speakCompletion
            speakCompletion = null
            if (stopRequested) return@post
            bargeMode = false
            if (callback != null && !busy) callback() else resumeListeningSoon()
        }
    }

    /** Make replies sound like a person, not a status readout. */
    private fun trimNum(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format("%.2f", v)

    private fun humanize(text: String): String {
        var t = text.trim()
            .replace("%", " percent")
            .replace("₹", "rupees ")
            .replace(Regex("\\s+"), " ")
        // Natural pauses help every TTS engine sound human.
        if (!t.endsWith(".") && !t.endsWith("!") && !t.endsWith("?")) {
            t += "."
        }
        return t
    }

    private fun speak(text: String, after: (() -> Unit)? = null) {
        val clean = humanize(text)
        if (clean.isEmpty() || clean == ".") {
            after?.invoke()
            return
        }
        lastSpoken = clean
        publish(clean, true)
        showBubbleBoth("🏹 $clean")
        if (!Prefs.replyAfterCommand(this)) {
            // Misal's direction: no spoken reply after a command.
            // Show it on screen only, listen again at once.
            after?.invoke()
            return
        }
        speakCompletion = after
        speakCompletionDone = false
        val geminiKey = Prefs.apiKey(this, Prefs.BRAIN_GEMINI)
        if (Prefs.realisticVoice(this) && !geminiKey.isNullOrBlank()) {
            // Realistic human voice via Gemini TTS (free tier, user's
            // own key). Falls back to phone TTS on any failure.
            worker.execute {
                val pcm = try {
                    geminiTtsPcm(clean, geminiKey)
                } catch (e: Exception) {
                    null
                }
                if (pcm != null && !stopRequested) {
                    playPcm(pcm)
                } else if (!stopRequested) {
                    main.post { speakWithPhoneTts(clean) }
                }
            }
            main.postDelayed({ if (!stopRequested) startBargeListening() }, 500)
            val waitMs = (4000 + clean.length * 110L).coerceAtMost(30000)
            main.postDelayed({ finishSpeaking() }, waitMs)
            return
        }
        speakWithPhoneTts(clean)
    }

    private fun speakWithPhoneTts(clean: String) {
        if (ttsReady) {
            applyVoiceSettings()
            val id = "arjuna-${System.currentTimeMillis()}"
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
            main.postDelayed({ if (!stopRequested) startBargeListening() }, 350)
            val waitMs = (1500 + clean.length * 75L).coerceAtMost(14000)
            main.postDelayed({ finishSpeaking() }, waitMs)
        } else {
            main.postDelayed({ finishSpeaking() }, 600)
        }
    }

    /**
     * Gemini Flash TTS: returns raw PCM 24kHz 16-bit mono.
     * Cached for repeated lines so they play instantly.
     */
    private fun geminiTtsPcm(text: String, apiKey: String): ByteArray? {
        val voice = Prefs.ttsVoice(this)
        val cacheKey = "$voice|$text"
        ttsCache[cacheKey]?.let { return it }
        val models = listOf(
            "gemini-3.8-flash-lite-tts",
            "gemini-3.8-flash-tts"
        )
        for (model in models) {
            try {
                val url = java.net.URL(
                    "https://generativelanguage.googleapis.com/v1beta/" +
                        "models/$model:generateContent"
                )
                val conn = url.openConnection()
                    as java.net.HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 6000
                conn.readTimeout = 20000
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("x-goog-api-key", apiKey)
                conn.doOutput = true
                val body = org.json.JSONObject().apply {
                    put("contents", org.json.JSONArray().put(
                        org.json.JSONObject().put(
                            "parts", org.json.JSONArray().put(
                                org.json.JSONObject().put("text", text)
                            )
                        )
                    ))
                    put("generationConfig", org.json.JSONObject().apply {
                        put("responseModalities",
                            org.json.JSONArray().put("AUDIO"))
                        put("speechConfig", org.json.JSONObject().apply {
                            put("voiceConfig", org.json.JSONObject().apply {
                                put("prebuiltVoiceConfig",
                                    org.json.JSONObject()
                                        .put("voiceName", voice))
                            })
                        })
                    })
                }
                conn.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
                if (conn.responseCode !in 200..299) continue
                val response = conn.inputStream.bufferedReader().readText()
                val data = org.json.JSONObject(response)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optJSONObject("inlineData")
                    ?.optString("data") ?: continue
                var pcm = android.util.Base64.decode(
                    data, android.util.Base64.DEFAULT
                )
                // Strip WAV header if present.
                if (pcm.size > 44 &&
                    pcm[0] == 'R'.code.toByte() &&
                    pcm[1] == 'I'.code.toByte()) {
                    pcm = pcm.copyOfRange(44, pcm.size)
                }
                if (ttsCache.size > 40) ttsCache.clear()
                ttsCache[cacheKey] = pcm
                return pcm
            } catch (e: Exception) {
                // Try next model, then phone TTS fallback.
            }
        }
        return null
    }

    private fun playPcm(pcm: ByteArray) {
        try {
            val sampleRate = 24000
            val minBuffer = android.media.AudioTrack.getMinBufferSize(
                sampleRate,
                android.media.AudioFormat.CHANNEL_OUT_MONO,
                android.media.AudioFormat.ENCODING_PCM_16BIT
            )
            val track = android.media.AudioTrack.Builder()
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(
                            android.media.AudioAttributes.USAGE_ASSISTANT
                        )
                        .setContentType(
                            android.media.AudioAttributes
                                .CONTENT_TYPE_SPEECH
                        )
                        .build()
                )
                .setAudioFormat(
                    android.media.AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(
                            android.media.AudioFormat.ENCODING_PCM_16BIT
                        )
                        .setChannelMask(
                            android.media.AudioFormat.CHANNEL_OUT_MONO
                        )
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, pcm.size))
                .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                .build()
            audioTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()
            val durationMs = pcm.size * 1000L / (sampleRate * 2)
            main.postDelayed({
                try { track.stop(); track.release() }
                catch (e: Exception) { /* ignore */ }
                if (audioTrack === track) audioTrack = null
                finishSpeaking()
            }, durationMs + 250)
        } catch (e: Exception) {
            finishSpeaking()
        }
    }

    // ---------- command execution ----------

    private fun runCommand(rawCommand: String) {
        if (busy) {
            // V22 silently DROPPED commands while busy. Queue one.
            val age = System.currentTimeMillis() - commandStartedAt
            if (age > 25000) {
                interruptCurrent(runNext = rawCommand)
            } else {
                queuedCommand = rawCommand
                publish("⏳ Pehla kaam chal raha hai, ye wala " +
                    "line mein hai: \"$rawCommand\"", true)
            }
            return
        }
        activeUntilMs = System.currentTimeMillis() + 45_000
        // Wake word is optional: "Arjuna, youtube kholo" works,
        // including Devanagari and split-word variants.
        val normalized = Normalize.devanagariToRoman(rawCommand.trim())
            .replace(Regex("(?i)^arjun a(?=[ ,])"), "arjuna")
        var command = normalized
            .replace(
                Regex(
                    "^(hey |ok |hello )?" +
                        "(arjuna|arjun|arjoona|arjoon|arjune)[, ]+",
                    RegexOption.IGNORE_CASE
                ), ""
            )
            .ifBlank { rawCommand }
        try {
            val vibrator = getSystemService(
                android.os.Vibrator::class.java
            )
            vibrator?.vibrate(
                android.os.VibrationEffect.createOneShot(
                    28, android.os.VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } catch (e: Exception) { /* haptics optional */ }
        if (command.lowercase() in listOf(
                "phir se karo", "phir se", "repeat", "dobara karo",
                "wahi karo", "again"
            ) && lastCommand.isNotEmpty()
        ) {
            command = lastCommand
        }
        busy = true
        bargeMode = false
        listening = false
        Diag.record(this, "command", command)
        Diag.listenState = "command chal raha"
        commandStartedAt = System.currentTimeMillis()
        lastCommand = command
        val custom = getSharedPreferences("custom_cmds", MODE_PRIVATE)
            .getString(command.trim().lowercase(), null)
        if (custom != null && custom.lowercase() !=
            command.trim().lowercase()
        ) {
            main.postDelayed({ runCommand(custom) }, 50)
            return
        }
        Prefs.addHistory(this, command)
        val gen = ++generation
        publish("🎙️ Suna: \"$command\" — kar raha hoon…", true)
        showBubbleBoth("🏹 \"$command\"")
        // Barge-in ear only if the task is still running after 3s
        // (cloud work). Instant commands must never be hijacked by
        // the interrupt listener — that was eating real commands.
        main.postDelayed({
            if (gen == generation && busy) startBargeListening()
        }, 3000)
        // Busy watchdog: a hung task must never block listening forever.
        main.postDelayed({
            if (gen == generation && busy && !stopRequested) {
                generation++
                busy = false
                Diag.record(this, "error",
                    "Command 30s mein khatam nahi hua: $command")
                publish("⚠️ Ye kaam atak gaya, chhod diya. " +
                    "Phir bolo…", true)
                scheduleStart(400)
            }
        }, 30000)
        worker.execute {
            try {
                val reply = execute(command, gen)
                if (gen != generation) return@execute // interrupted
                busy = false
                Diag.record(this@SessionService, "result", reply)
                val queued = queuedCommand
                queuedCommand = null
                if (!stopRequested && queued != null) {
                    main.post { runCommand(queued) }
                } else if (!stopRequested) {
                    if (reply.isNotBlank()) {
                        val secs = (System.currentTimeMillis() -
                            commandStartedAt) / 1000.0
                        val timed = "$reply (${String.format("%.1f", secs)}s)"
                        publish("✓ $timed", true)
                        showBubbleBoth("✓ $timed")
                        speak(reply) { startListening() }
                    } else startListening()
                }
            } catch (e: Exception) {
                if (gen != generation) return@execute
                busy = false
                Diag.record(this@SessionService, "error",
                    "Command fail: ${e.javaClass.simpleName} ${e.message}")
                if (!stopRequested) {
                    speak("Kuch gadbad ho gayi: ${e.message ?: "unknown error"}") {
                        startListening()
                    }
                }
            }
        }
    }

    private fun execute(command: String, gen: Int = generation): String {
        // 1) Instant deep-link commands (YouTube/Google/Maps search etc.)
        //    — under a second, no AI call at all.
        FastPath.parse(command)?.let { return executeFast(it) }

        val brain = Prefs.brain(this)
        if (brain == Prefs.BRAIN_OFFLINE) {
            return executeAction(OfflineBrain.parse(command))
        }
        // 2) Direct commands (open app, tap, scroll, type...) also run
        //    locally and instantly, even in cloud mode.
        val direct = OfflineBrain.parse(command, allowBareApp = false)
        if (direct.type != "ask") {
            return executeAction(direct)
        }
        // 3) Compound instant commands: "open youtube search tech news
        //    and then scroll down" — run each part locally, no AI wait.
        val parts = command.split(
            Regex("(?i)\\s+(?:and then|then|phir|uske baad)\\s+")
        ).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size in 2..4) {
            val plans = parts.map { part ->
                val fast = FastPath.parse(part)
                val directPart = OfflineBrain.parse(part, allowBareApp = false)
                when {
                    fast != null -> ({ executeFast(fast) })
                    directPart.type != "ask" -> ({ executeAction(directPart) })
                    else -> null
                }
            }
            if (plans.all { it != null }) {
                var last = ""
                for (plan in plans) {
                    if (stopRequested) break
                    last = plan!!.invoke()
                    Thread.sleep(450)
                }
                return last
            }
        }
        // 4) Only genuinely open-ended tasks go to the cloud brain.
        if (brain != Prefs.BRAIN_CUSTOM &&
            !Prefs.hasApiKey(this, brain)) {
            return "Ye wala kaam cloud brain mangta hai aur key " +
                "saved nahi hai. Direct commands chalenge — jaise " +
                "\"YouTube kholo\", \"scroll down\", \"torch on\"."
        }
        return executeCloud(command, gen)
    }

    /** Executes a FastPath plan immediately via Android intents. */
    /**
     * Launch an activity from the background. Android blocks plain
     * service startActivity; the accessibility service context and
     * the overlay permission are the two routes that actually open
     * apps like YouTube from a voice command.
     */
    fun launch(intent: Intent): Boolean {
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        val controls = ArjunaControlsService.instance
        if (controls != null) {
            try {
                controls.startActivity(intent)
                return true
            } catch (e: Exception) { /* try own context */ }
        }
        return try {
            startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun executeFast(plan: FastPath.Plan): String {
        val q = Uri.encode(plan.query)
        fun view(url: String, pkg: String? = null): Boolean {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) intent.setPackage(pkg)
            val ok = launch(intent)
            return if (ok) true
            else if (pkg != null) view(url, null) else false
        }
        return when (plan.kind) {
            "say" -> plan.query
            "click_nth" -> {
                val controls = ArjunaControlsService.instance
                if (controls == null) {
                    "Click ke liye Arjun Controls ON karo (SETUP step 3)."
                } else if (controls.tapNth(plan.query.toIntOrNull() ?: 1)) {
                    "Click kar diya."
                } else {
                    "Screen par utne button nahi mile."
                }
            }
            "todo_add" -> {
                val prefs = getSharedPreferences("todo", MODE_PRIVATE)
                val list = prefs.getString("list", "").orEmpty()
                val updated = if (list.isBlank()) plan.query
                else "$list\n${plan.query}"
                prefs.edit().putString("list", updated).apply()
                "Task add kar diya: ${plan.query}"
            }
            "todo_list" -> {
                val list = getSharedPreferences("todo", MODE_PRIVATE)
                    .getString("list", "").orEmpty()
                if (list.isBlank()) "Koi task nahi hai. Mast!"
                else "Tumhare task:\n" + list.lines()
                    .mapIndexed { i, t -> "${i + 1}. $t" }
                    .joinToString("\n")
            }
            "todo_done" -> {
                val prefs = getSharedPreferences("todo", MODE_PRIVATE)
                val lines = prefs.getString("list", "").orEmpty()
                    .lines().filter { it.isNotBlank() }
                if (lines.isEmpty()) "Koi task bacha hi nahi."
                else {
                    prefs.edit().putString(
                        "list", lines.drop(1).joinToString("\n")
                    ).apply()
                    "Done: ${lines.first()}. Bache: ${lines.size - 1} task."
                }
            }
            "water" -> {
                val prefs = getSharedPreferences("water", MODE_PRIVATE)
                val today = java.time.LocalDate.now().toString()
                val count = prefs.getInt(today, 0) + 1
                prefs.edit().putInt(today, count).apply()
                "Paani ka glass $count ho gaya aaj. " +
                    if (count >= 8) "Target complete!"
                    else "Aur ${8 - count} glass baaki."
            }
            "stopwatch_start" -> {
                getSharedPreferences("stopwatch", MODE_PRIVATE).edit()
                    .putLong("start", System.currentTimeMillis()).apply()
                "Stopwatch start! Band karne ko bolo: kitna time hua."
            }
            "stopwatch_stop" -> {
                val start = getSharedPreferences("stopwatch", MODE_PRIVATE)
                    .getLong("start", 0)
                if (start == 0L) "Stopwatch chalu hi nahi tha."
                else {
                    val secs = (System.currentTimeMillis() - start) / 1000
                    "Time: ${secs / 60} minute ${secs % 60} second."
                }
            }
            "formula" -> listOf(
                "Work-Energy: W = delta KE = (1/2)mv^2 - (1/2)mu^2",
                "Power: P = W/t = F.v",
                "Centripetal force: F = mv^2/r",
                "Torque: tau = r x F = I.alpha",
                "Moment of inertia (disc): I = (1/2)MR^2",
                "pH = -log[H+], pOH = 14 - pH",
                "Molarity: M = moles / litre solution",
                "Distance formula: sqrt((x2-x1)^2 + (y2-y1)^2)",
                "Circle: x^2 + y^2 + 2gx + 2fy + c = 0",
                "Slope: m = tan(theta), parallel lines m1 = m2"
            ).random()
            "vocab" -> listOf(
                "Resilience = mushkil mein bhi tikne ki taakat",
                "Consistent = roz bina ruke, ek jaisa",
                "Leverage = chhoti taakat se bada kaam",
                "Iterate = sudhaar karke phir try karna",
                "Validate = sach hai ya nahi, jaanchna",
                "Compound = byaaj par byaaj, badhta hua asar"
            ).random()
            "quote" -> listOf(
                "Roz 1 percent behtar, saal mein 37 guna.",
                "Pehla customer motivation se nahi, kaam se aata hai.",
                "Jo aaj mushkil hai, wahi kal tumhari pehchan hai.",
                "Soch badi rakho, kadam aaj ka rakho.",
                "Haar tab hoti hai jab ruk jao."
            ).random()
            "expense_add" -> {
                val prefs = getSharedPreferences("expenses", MODE_PRIVATE)
                val today = java.time.LocalDate.now().toString()
                val total = prefs.getInt(today, 0) +
                    (plan.query.toIntOrNull() ?: 0)
                prefs.edit().putInt(today, total).apply()
                "Kharcha note kar liya: Rs ${plan.query}" +
                    (if (plan.app.isNotBlank()) " (${plan.app})" else "") +
                    ". Aaj ka total: Rs $total."
            }
            "expense_total" -> {
                val prefs = getSharedPreferences("expenses", MODE_PRIVATE)
                val today = java.time.LocalDate.now().toString()
                "Aaj ka total kharcha: Rs ${prefs.getInt(today, 0)}."
            }
            "habit_check" -> {
                val prefs = getSharedPreferences("habit", MODE_PRIVATE)
                val today = java.time.LocalDate.now()
                val last = prefs.getString("last", "")
                val streak = when (last) {
                    today.toString() -> prefs.getInt("streak", 1)
                    today.minusDays(1).toString() ->
                        prefs.getInt("streak", 0) + 1
                    else -> 1
                }
                prefs.edit().putString("last", today.toString())
                    .putInt("streak", streak).apply()
                "Habit done! Tumhari streak: $streak din. Lage raho Misal!"
            }
            "breathing" -> {
                main.postDelayed({ setTorch(true, "") }, 4000)
                main.postDelayed({ setTorch(false, "") }, 8000)
                "Aankhein band karo. 4 second saans andar... " +
                    "4 second roko... 4 second bahar. Teen baar karo."
            }
            "bmi" -> {
                val weight = plan.query.toDoubleOrNull() ?: 0.0
                var heightCm = plan.app.toDoubleOrNull() ?: 0.0
                if (heightCm in 3.0..8.0) heightCm *= 30.48
                val bmi = if (heightCm > 0) {
                    weight / Math.pow(heightCm / 100, 2.0)
                } else 0.0
                val label = when {
                    bmi < 18.5 -> "underweight"
                    bmi < 25 -> "healthy"
                    bmi < 30 -> "overweight"
                    else -> "obese"
                }
                "BMI: %.1f ($label)".format(bmi)
            }
            "read_clipboard" -> {
                val cm = getSystemService(
                    android.content.ClipboardManager::class.java
                )
                val text = cm.primaryClip?.getItemAt(0)
                    ?.coerceToText(this)?.toString().orEmpty()
                if (text.isBlank()) "Clipboard khaali hai."
                else "Clipboard mein hai: ${text.take(200)}"
            }
            "study_topic" -> {
                val topics = listOf(
                    "Physics: Work, Energy and Power ke numericals",
                    "Chemistry: GOC ke effects revise karo",
                    "Maths: Straight Line ke 10 questions",
                    "Physics: Rotational Motion ke formulas",
                    "Chemistry: Hydrocarbon naming practice",
                    "Maths: Circle ke theorems",
                    "Physics: Circular Motion PYQ",
                    "Chemistry: Isomerism examples"
                )
                "Aaj ka revision topic: ${topics.random()}"
            }
            "qr_scan" -> {
                val intent = Intent("com.google.zxing.client.android.SCAN")
                if (launch(intent)) "QR scanner khol diya."
                else {
                    launch(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
                    "QR app nahi mila, camera khol diya."
                }
            }
            "days_after" -> {
                val days = plan.query.toLongOrNull() ?: 0
                val date = java.time.LocalDate.now().plusDays(days)
                "$days din baad date hogi: $date"
            }
            "password_gen" -> {
                val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#%"
                val pwd = (1..14).map { chars.random() }.joinToString("")
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("password", pwd)
                )
                "Strong password banakar copy kar diya. Kahin safe jagah paste karke rakho."
            }
            "screen_time" -> {
                val intent = Intent(
                    android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS
                )
                if (launch(intent)) "Screen time settings khol di."
                else "Settings nahi khuli."
            }
            "find_phone" -> {
                val am = getSystemService(android.media.AudioManager::class.java)
                am.setStreamVolume(
                    android.media.AudioManager.STREAM_RING,
                    am.getStreamMaxVolume(
                        android.media.AudioManager.STREAM_RING
                    ), 0
                )
                setTorch(true, "")
                main.postDelayed({ setTorch(false, "") }, 3000)
                "Main yahan hoon Misal! Volume full, torch on kar di."
            }
            "emi" -> {
                val principal = (plan.query.toDoubleOrNull() ?: 0.0) * 100000
                val years = plan.app.toIntOrNull() ?: 5
                val r = 0.09 / 12
                val n = years * 12
                val emi = if (principal > 0) {
                    principal * r * Math.pow(1 + r, n.toDouble()) /
                        (Math.pow(1 + r, n.toDouble()) - 1)
                } else 0.0
                "Lagbhag EMI: Rs ${emi.toInt()} per month " +
                    "(${plan.query} lakh, $years saal, 9% interest par)."
            }
            "storage" -> {
                val stat = android.os.StatFs(
                    android.os.Environment.getDataDirectory().path
                )
                val freeGb = stat.availableBytes / 1_000_000_000.0
                val totalGb = stat.totalBytes / 1_000_000_000.0
                "Storage: %.1f GB free hai, total %.1f GB.".format(
                    freeGb, totalGb
                )
            }
            "focus_mode" -> {
                val nm = getSystemService(
                    android.app.NotificationManager::class.java
                )
                if (nm.isNotificationPolicyAccessGranted) {
                    nm.setInterruptionFilter(
                        android.app.NotificationManager
                            .INTERRUPTION_FILTER_PRIORITY
                    )
                    "Focus mode on. Sirf important notifications aayengi."
                } else {
                    launch(
                        Intent(
                            android.provider.Settings
                                .ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
                        )
                    )
                    "Focus mode ke liye Do Not Disturb access do, " +
                        "settings khol di hai."
                }
            }
            "calendar_event" -> {
                val intent = Intent(Intent.ACTION_INSERT).apply {
                    data = android.provider.CalendarContract.Events.CONTENT_URI
                    putExtra(
                        android.provider.CalendarContract.Events.TITLE,
                        plan.query
                    )
                }
                if (launch(intent)) "Calendar khol diya: ${plan.query}"
                else "Calendar nahi khula."
            }
            "teach_custom" -> {
                val prefs = getSharedPreferences("custom_cmds", MODE_PRIVATE)
                prefs.edit().putString(plan.app, plan.query).apply()
                "Yaad kar liya: jab tum \"${plan.app}\" bologe, " +
                    "main \"${plan.query}\" karunga."
            }
            "youtube_search" -> {
                if (view(
                        "https://www.youtube.com/results?search_query=$q",
                        "com.google.android.youtube"
                    )) {
                    "YouTube par \"${plan.query}\" search kar diya."
                } else {
                    "YouTube nahi khula — Arjun Controls ON karo " +
                        "(SETUP step 3), phir phir bolo."
                }
            }
            "google_search" -> {
                if (view("https://www.google.com/search?q=$q")) {
                    "\"${plan.query}\" search kar diya."
                } else {
                    "Browser nahi khula — Arjun Controls ON karo " +
                        "(SETUP step 3)."
                }
            }
            "maps_search" -> {
                if (!view("geo:0,0?q=$q", "com.google.android.apps.maps")) {
                    view("https://www.google.com/maps/search/?api=1&query=$q")
                }
                "Maps par \"${plan.query}\" khol diya."
            }
            "playstore_search" -> {
                if (!view("market://search?q=$q&c=apps")) {
                    view("https://play.google.com/store/search?q=$q&c=apps")
                }
                "Play Store par \"${plan.query}\" search kar diya."
            }
            "spotify_search" -> {
                if (!view("spotify:search:${plan.query}", "com.spotify.music")) {
                    view("https://open.spotify.com/search/$q")
                }
                "Spotify par \"${plan.query}\" search kar diya."
            }
            "instagram_search" -> {
                if (view(
                        "https://www.instagram.com/explore/search/keyword/?q=$q"
                    )) {
                    "Instagram par \"${plan.query}\" search kar diya."
                } else "Instagram nahi khula — Controls ON karo."
            }
            "app_search" -> {
                val controls = ArjunaControlsService.instance
                val opened = controls?.openApp(plan.app)
                    ?: openAppFallback(plan.app)
                    ?: return "\"${plan.app}\" naam ka app nahi mila."
                var searchTapped = false
                if (controls != null) {
                    for (attempt in 1..6) {
                        if (controls.tapText("Search") ||
                            controls.tapText("search")) {
                            searchTapped = true
                            break
                        }
                        Thread.sleep(220)
                    }
                }
                if (controls != null && searchTapped) {
                    Thread.sleep(300)
                    if (controls.typeText(plan.query)) {
                        Thread.sleep(150)
                        controls.pressEnter()
                        return "$opened mein \"${plan.query}\" search kar diya."
                    }
                }
                // App opened but its search box was not reachable: fall
                // back to a web search instead of looping or failing.
                view("https://www.google.com/search?q=" +
                    Uri.encode(plan.app + " " + plan.query))
                "$opened khol diya, search web par kar diya."
            }
            "open_app" -> {
                val controls = ArjunaControlsService.instance
                val opened = controls?.openApp(plan.app)
                    ?: openAppFallback(plan.app)
                if (opened != null) "$opened khol diya."
                else "\"${plan.app}\" naam ka app nahi mila."
            }
            "incognito" -> openIncognito()
            "new_tab" -> {
                val controls = ArjunaControlsService.instance
                if (controls != null &&
                    controls.currentAppPackage().contains("chrome")) {
                    controls.tapText("New tab") ||
                        controls.tapText("Tabs")
                    Thread.sleep(500)
                    controls.tapText("New tab")
                    "Naya tab khol diya."
                } else {
                    view("about:blank", "com.android.chrome")
                    "Chrome mein naya tab khol diya."
                }
            }
            "close_tab" -> {
                val controls = ArjunaControlsService.instance
                if (controls != null &&
                    (controls.tapText("Close tab") ||
                        controls.tapTextSearching("Close tab"))) {
                    "Tab band kar diya."
                } else "Tab band karne ka button nahi mila."
            }
            "next_tab", "prev_tab" -> {
                val controls = ArjunaControlsService.instance
                if (controls == null) {
                    "Pehle Arjuna Controls on karo."
                } else {
                    // Swiping Chrome's address bar switches tabs.
                    if (plan.kind == "next_tab") {
                        controls.swipeNormalized(720, 82, 280, 82)
                    } else {
                        controls.swipeNormalized(280, 82, 720, 82)
                    }
                    "Tab switch kar diya."
                }
            }
            "timer" -> {
                val secs = plan.query.toIntOrNull() ?: 0
                try {
                    launch(
                        Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_LENGTH, secs
                            )
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_MESSAGE,
                                "Arjuna timer"
                            )
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_SKIP_UI, true
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    val mins = secs / 60
                    if (mins > 0) "$mins minute ka timer lag gaya."
                    else "$secs second ka timer lag gaya."
                } catch (e: Exception) {
                    "Timer app nahi mila."
                }
            }
            "alarm" -> {
                val parts = plan.query.split(":")
                val h = parts.getOrNull(0)?.toIntOrNull() ?: 7
                val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                try {
                    launch(
                        Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                            .putExtra(android.provider.AlarmClock.EXTRA_HOUR, h)
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_MINUTES, m
                            )
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_MESSAGE,
                                "Arjuna alarm"
                            )
                            .putExtra(
                                android.provider.AlarmClock.EXTRA_SKIP_UI, true
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "Alarm lag gaya, $h:${String.format("%02d", m)} baje."
                } catch (e: Exception) {
                    "Alarm app nahi mila."
                }
            }
            "volume" -> {
                val audio = getSystemService(
                    Context.AUDIO_SERVICE
                ) as android.media.AudioManager
                val stream = android.media.AudioManager.STREAM_MUSIC
                when (plan.query) {
                    "mute" -> audio.setStreamVolume(stream, 0, 0)
                    "max" -> audio.setStreamVolume(
                        stream, audio.getStreamMaxVolume(stream), 0
                    )
                    "down" -> audio.adjustStreamVolume(
                        stream,
                        android.media.AudioManager.ADJUST_LOWER, 0
                    )
                    else -> audio.adjustStreamVolume(
                        stream,
                        android.media.AudioManager.ADJUST_RAISE, 0
                    )
                }
                val pct = audio.getStreamVolume(stream) * 100 /
                    audio.getStreamMaxVolume(stream).coerceAtLeast(1)
                "Volume $pct percent."
            }
            "battery" -> {
                val bm = getSystemService(
                    Context.BATTERY_SERVICE
                ) as android.os.BatteryManager
                val level = bm.getIntProperty(
                    android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY
                )
                val charging = bm.isCharging
                "Battery $level percent hai" +
                    if (charging) ", charge ho rahi hai." else "."
            }
            "time_now" -> {
                val now = java.util.Date()
                val time = java.text.SimpleDateFormat(
                    "h:mm a", Locale("en", "IN")
                ).format(now)
                val day = java.text.SimpleDateFormat(
                    "EEEE, d MMMM", Locale("en", "IN")
                ).format(now)
                "Abhi $time baje hain, $day."
            }
            "calculator" -> {
                val parts = plan.query.split(" ")
                val a = parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0
                val op = parts.getOrNull(1) ?: "+"
                val b = parts.getOrNull(2)?.toDoubleOrNull() ?: 0.0
                val result = when (op) {
                    "guna", "times", "x", "*" -> a * b
                    "minus", "-" -> a - b
                    "bhaag", "divide", "/" ->
                        if (b == 0.0) Double.NaN else a / b
                    else -> a + b
                }
                if (result.isNaN()) "Zero se bhaag nahi hota Misal."
                else {
                    val pretty = if (result % 1.0 == 0.0) {
                        result.toLong().toString()
                    } else String.format("%.2f", result)
                    "Jawab hai $pretty."
                }
            }
            "note_add" -> {
                Prefs.addNote(this, plan.query)
                "Note kar liya: ${plan.query}"
            }
            "note_list" -> {
                val notes = Prefs.notes(this)
                if (notes.isEmpty()) "Koi note nahi hai. Bolo: note karo, phir baat."
                else "Tumhare notes: " + notes.takeLast(8)
                    .joinToString(". ") + "."
            }
            "note_clear" -> {
                Prefs.clearNotes(this)
                "Saare notes saaf kar diye."
            }
            "dial" -> {
                try {
                    launch(
                        Intent(
                            Intent.ACTION_DIAL,
                            Uri.parse("tel:${plan.query}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "Dialer khol diya, number bhara hai. Call tum dabao."
                } catch (e: Exception) {
                    "Dialer nahi khula."
                }
            }
            "torch" -> setTorch(plan.query == "on", "")
            "volume_pct" -> {
                val audio = getSystemService(
                    Context.AUDIO_SERVICE
                ) as android.media.AudioManager
                val stream = android.media.AudioManager.STREAM_MUSIC
                val pct = plan.query.toIntOrNull() ?: 50
                audio.setStreamVolume(
                    stream,
                    audio.getStreamMaxVolume(stream) * pct / 100, 0
                )
                "Volume $pct percent kar diya."
            }
            "brightness_pct" -> {
                if (!android.provider.Settings.System.canWrite(this)) {
                    try {
                        launch(
                            Intent(
                                android.provider.Settings
                                    .ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:$packageName")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) { /* ignore */ }
                    "Brightness permission do, screen khol di."
                } else {
                    val pct = plan.query.toIntOrNull() ?: 50
                    android.provider.Settings.System.putInt(
                        contentResolver,
                        android.provider.Settings.System
                            .SCREEN_BRIGHTNESS_MODE,
                        android.provider.Settings.System
                            .SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    android.provider.Settings.System.putInt(
                        contentResolver,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS,
                        (255 * pct / 100).coerceIn(10, 255)
                    )
                    "Brightness $pct percent kar di."
                }
            }
            "percent" -> {
                val base = plan.app.toDoubleOrNull() ?: 0.0
                val pct = plan.query.toDoubleOrNull() ?: 0.0
                "Jawab hai ${trimNum(base * pct / 100)}."
            }
            "share_text" -> {
                try {
                    launch(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, plan.query)
                        }.let {
                            Intent.createChooser(it, "Share karo")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                    "Share screen khol di."
                } catch (e: Exception) { "Share nahi hua." }
            }
            "sms_msg" -> {
                try {
                    launch(
                        Intent(
                            Intent.ACTION_SENDTO,
                            Uri.parse("smsto:" + plan.app)
                        ).putExtra("sms_body", plan.query)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "SMS likh diya, bhejna tum dabao."
                } catch (e: Exception) { "SMS app nahi khula." }
            }
            "whatsapp_msg" -> whatsappMessage(plan.app, plan.query)
            "global" -> {
                val ok = ArjunaControlsService.instance
                    ?.global(plan.query) == true
                if (ok) "Ho gaya." else {
                    "Arjun Controls on karo, phir ye hoga."
                }
            }
            "screenshot" -> {
                val ok = ArjunaControlsService.instance
                    ?.global("screenshot") == true
                if (ok) "Screenshot le liya." else {
                    "Screenshot nahi ho paya."
                }
            }
            "camera" -> {
                try {
                    launch(
                        Intent(
                            android.provider.MediaStore
                                .ACTION_IMAGE_CAPTURE
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "Camera khol diya."
                } catch (e: Exception) { "Camera nahi khula." }
            }
            "brightness" -> {
                if (!android.provider.Settings.System
                        .canWrite(this)) {
                    try {
                        launch(
                            Intent(
                                android.provider.Settings
                                    .ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:$packageName")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) { /* ignore */ }
                    "Brightness ke liye permission do, screen khol di."
                } else {
                    val resolver = contentResolver
                    val current = try {
                        android.provider.Settings.System.getInt(
                            resolver,
                            android.provider.Settings.System
                                .SCREEN_BRIGHTNESS
                        )
                    } catch (e: Exception) { 128 }
                    val next = when (plan.query) {
                        "max" -> 255
                        "down" -> (current - 60).coerceAtLeast(10)
                        else -> (current + 60).coerceAtMost(255)
                    }
                    android.provider.Settings.System.putInt(
                        resolver,
                        android.provider.Settings.System
                            .SCREEN_BRIGHTNESS_MODE,
                        android.provider.Settings.System
                            .SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    android.provider.Settings.System.putInt(
                        resolver,
                        android.provider.Settings.System
                            .SCREEN_BRIGHTNESS, next
                    )
                    "Brightness ${next * 100 / 255} percent kar di."
                }
            }
            "settings" -> {
                val action = when (plan.query) {
                    "wifi" -> android.provider.Settings
                        .ACTION_WIFI_SETTINGS
                    "bluetooth" -> android.provider.Settings
                        .ACTION_BLUETOOTH_SETTINGS
                    else -> android.provider.Settings
                        .ACTION_AIRPLANE_MODE_SETTINGS
                }
                try {
                    launch(
                        Intent(action)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "Settings khol di."
                } catch (e: Exception) { "Settings nahi khuli." }
            }
            "dnd" -> {
                val nm = getSystemService(
                    android.app.NotificationManager::class.java
                )
                if (nm?.isNotificationPolicyAccessGranted == true) {
                    val on = nm.currentInterruptionFilter !=
                        android.app.NotificationManager
                            .INTERRUPTION_FILTER_NONE
                    nm.setInterruptionFilter(
                        if (on) {
                            android.app.NotificationManager
                                .INTERRUPTION_FILTER_NONE
                        } else {
                            android.app.NotificationManager
                                .INTERRUPTION_FILTER_ALL
                        }
                    )
                    if (on) "Do Not Disturb on." else "DND off."
                } else {
                    try {
                        launch(
                            Intent(
                                android.provider.Settings
                                    .ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) { /* ignore */ }
                    "DND permission wali screen khol di."
                }
            }
            "media" -> {
                val am = getSystemService(
                    android.media.AudioManager::class.java
                )
                val key = when (plan.query) {
                    "next" -> android.view.KeyEvent
                        .KEYCODE_MEDIA_NEXT
                    "previous" -> android.view.KeyEvent
                        .KEYCODE_MEDIA_PREVIOUS
                    "pause" -> android.view.KeyEvent
                        .KEYCODE_MEDIA_PAUSE
                    else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                }
                am?.dispatchMediaKeyEvent(
                    android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_DOWN, key
                    )
                )
                am?.dispatchMediaKeyEvent(
                    android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_UP, key
                    )
                )
                "Ho gaya."
            }
            "coin" -> if (kotlin.random.Random.nextBoolean()) {
                "Heads aaya."
            } else "Tails aaya."
            "dice" -> "Pasa: ${kotlin.random.Random.nextInt(1, 7)} aaya."
            "convert" -> {
                val v = plan.query.toDoubleOrNull() ?: 0.0
                val out = when (plan.app) {
                    "km", "kilometer" ->
                        "${trimNum(v * 0.621371)} mile"
                    "mile" -> "${trimNum(v * 1.60934)} kilometer"
                    "kg" -> "${trimNum(v * 2.20462)} pound"
                    "pound" -> "${trimNum(v * 0.453592)} kg"
                    "celsius" ->
                        "${trimNum(v * 9 / 5 + 32)} fahrenheit"
                    else -> "${trimNum((v - 32) * 5 / 9)} celsius"
                }
                "$v ${plan.app} matlab $out."
            }
            "power" -> {
                val v = plan.query.toDoubleOrNull() ?: 0.0
                val out = when (plan.app) {
                    "square", "varg" -> v * v
                    "cube" -> v * v * v
                    else -> kotlin.math.sqrt(v)
                }
                "Jawab ${trimNum(out)} hai."
            }
            "days_left" -> {
                val cal = java.util.Calendar.getInstance()
                val dayOfYear = cal.get(java.util.Calendar.DAY_OF_YEAR)
                val maxDay = cal.getActualMaximum(
                    java.util.Calendar.DAY_OF_YEAR
                )
                "Saal khatam hone mein ${maxDay - dayOfYear} din bache hain."
            }
            "joke" -> listOf(
                "Teacher: Homework kahan hai? Student: Sir, woh " +
                    "cloud par hai, download ho raha hai.",
                "Phone ne charger se kaha, tum bina main adhoora hoon.",
                "WiFi slow tha, toh maine router ko motivate kiya, " +
                    "ab woh bhi thak gaya hai."
            ).random()
            "copy_last" -> {
                val cm = getSystemService(
                    android.content.ClipboardManager::class.java
                )
                cm?.setPrimaryClip(
                    android.content.ClipData.newPlainText(
                        "Arjun", lastSpoken
                    )
                )
                "Copy kar diya."
            }
            else -> "Ye command samajh nahi aaya."
        }
    }

    /**
     * WhatsApp message: opens the chat, types the message, and asks
     * before pressing Send — sending is always the user's decision.
     */
    private fun whatsappMessage(contact: String, message: String): String {
        val controls = ArjunaControlsService.instance
            ?: return "Pehle Arjuna Controls on karo, phir WhatsApp message bhej sakunga."
        val opened = controls.openApp("WhatsApp")
            ?: return "WhatsApp nahi mila."
        Thread.sleep(1400)
        if (controls.tapText("Search") || controls.tapText("search")) {
            Thread.sleep(600)
            controls.typeText(contact)
            Thread.sleep(900)
        }
        if (!controls.tapTextSearching(contact)) {
            return "$opened khol diya, lekin \"$contact\" wala chat nahi mila."
        }
        Thread.sleep(900)
        if (!controls.typeText(message)) {
            return "Chat khul gaya, lekin message box nahi mila."
        }
        val allowed = controls.awaitConfirm(
            "WhatsApp par $contact ko ye bhejun?\n\"$message\""
        )
        if (!allowed) return "Message likh diya hai, bheja nahi. Tum check kar lo."
        Thread.sleep(300)
        return if (controls.tapText("Send")) {
            "$contact ko message bhej diya."
        } else {
            "Send button nahi mila, message likha hai — tum bhej do."
        }
    }

    /**
     * Incognito: try Chrome's incognito intent first; if the screen does
     * not show incognito, open Chrome and tap through its menu like a
     * human would. Verifies from the actual screen text.
     */
    private fun openIncognito(): String {
        val controls = ArjunaControlsService.instance
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("about:blank"))
                .setPackage("com.android.chrome")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("com.android.chrome.incognito_mode", true)
                .putExtra(
                    "com.google.android.apps.chrome.EXTRA_OPEN_NEW_INCOGNITO_TAB",
                    true
                )
            launch(intent)
        } catch (e: Exception) {
            // Chrome missing or intent refused; menu path below.
        }
        Thread.sleep(1100)
        if (controls != null) {
            val screen = controls.screenTextsForBrain().lowercase()
            if (screen.contains("incognito") &&
                (screen.contains("gone incognito") ||
                    screen.contains("private") ||
                    screen.contains("incognito tab"))) {
                return "Incognito tab khul gaya."
            }
            // Menu path: More options -> New Incognito tab.
            if (controls.tapText("More options") ||
                controls.tapText("More")) {
                Thread.sleep(650)
                if (controls.tapTextSearching("New Incognito tab")) {
                    Thread.sleep(700)
                    return "Incognito tab khul gaya."
                }
            }
            if (controls.tapTextSearching("New Incognito tab")) {
                return "Incognito tab khul gaya."
            }
        }
        return "Chrome khol diya, lekin incognito tab ka button nahi mila. " +
            "Arjuna Controls on hai na?"
    }

    private fun executeCloud(goal: String, gen: Int = generation): String {
        val controls = ArjunaControlsService.instance
            ?: return "Pehle Arjuna Controls on karo (Accessibility), " +
                "tabhi main screen dekh kar kaam kar sakta hoon."
        val history = ArrayList<String>()
        val seenActions = HashMap<String, Int>()
        var lastScreenHash = 0
        var lastSay = ""
        // Each round = one cloud call, but the model can batch up to 3
        // predictable actions, so complex tasks finish in a few rounds
        // (seconds), not one slow round-trip per tap.
        var forceScreenshot = false
        for (round in 1..MAX_CLOUD_STEPS) {
            if (stopRequested || gen != generation) return ""
            val texts = controls.screenTextsForBrain()
            // Accessibility tree first: when it exposes enough labelled
            // elements with exact coordinates, skip the screenshot —
            // faster upload, faster model, pixel-exact taps. Vision is
            // the fallback for sparse/custom-drawn screens or failures.
            val itemCount = texts.count { it == '\n' } + 1
            val screenshot = if (forceScreenshot || itemCount < 10) {
                controls.screenshotJpegBase64()
            } else null
            forceScreenshot = false
            val actions = try {
                CloudBrain.nextActions(this, goal, history, texts, screenshot)
            } catch (e: CloudBrain.BrainException) {
                return e.message ?: "Cloud brain se jawab nahi aaya."
            }
            val screenHash = texts.hashCode()
            for (action in actions) {
                if (stopRequested || gen != generation) return ""
                if (action.say.isNotBlank()) {
                    lastSay = action.say
                    main.post {
                        publish(action.say, true)
                        showBubbleBoth("🏹 ${action.say}")
                    }
                }
                when (action.type) {
                    "done", "ask" -> return action.say.ifBlank { lastSay }
                        .ifBlank { "Ho gaya." }
                    "stop" -> {
                        main.post { shutdown("Session band kar diya.") }
                        return ""
                    }
                }
                // Anti-loop: same action on an unchanged screen = stuck.
                val actionKey = action.type + "|" + action.text + "|" +
                    action.x + "," + action.y
                val repeats = (seenActions[actionKey] ?: 0) + 1
                seenActions[actionKey] = repeats
                if (repeats >= 3 ||
                    (repeats >= 2 && screenHash == lastScreenHash)) {
                    return "Wahi step repeat ho raha tha, isliye ruk gaya. " +
                        "Screen par jo dikh raha hai wahan se aage bolo, " +
                        "main phir try karunga."
                }
                if (action.isSensitive()) {
                    val allowed = controls.awaitConfirm(
                        "Arjuna ye karna chahta hai: ${action.type} ${action.text}\n" +
                            "Ye paisa/data wala step ho sakta hai. Allow karun?"
                    )
                    if (!allowed) {
                        return "Theek hai, woh step nahi kiya. Aage bolo."
                    }
                }
                val result = executeAction(action, speakResult = false)
                if (result.contains("nahi mila") ||
                    result.contains("nahi ho paya")) {
                    forceScreenshot = true
                }
                history.add("${action.type} ${action.text} -> $result")
                Thread.sleep(
                    when (action.type) {
                        "open_app" -> 650
                        "tap", "tap_text" -> 300
                        "type" -> 180
                        else -> 240
                    }
                )
            }
            lastScreenHash = screenHash
        }
        return lastSay.ifBlank { "Kaafi steps ho gaye, yahin rukta hoon. Aage bolo." }
    }

    /** Runs one action; returns a short spoken result. */
    private fun executeAction(action: AgentAction, speakResult: Boolean = true): String {
        if (action.type in listOf(
                "tap_text", "tap", "scroll_down", "scroll_up", "type",
                "point_text", "back", "home", "recents", "notifications",
                "scroll_left", "scroll_right", "edit", "delete_text",
                "long_press_text", "double_tap_text",
                "read_notifications"
            ) && ArjunaControlsService.instance == null
        ) {
            return "Click/scroll/type ke liye Arjun Controls ON karo: " +
                "app ke SETUP card mein step 3. iQOO par pehle App " +
                "info, phir Allow restricted settings."
        }
        val controls = ArjunaControlsService.instance
        fun needControls(): String =
            "Pehle Arjuna Controls on karo. App kholo, Enable app access dabao."

        val result = when (action.type) {
            "stop" -> {
                main.post { shutdown(action.say.ifBlank { "Session band kar diya." }) }
                ""
            }
            "ask", "done" -> action.say
            "wait" -> { Thread.sleep(1500); action.say }
            "back", "home", "recents", "notifications" -> {
                if (controls == null) needControls()
                else if (controls.global(action.type)) action.say.ifBlank { "Ho gaya." }
                else "Nahi ho paya."
            }
            "scroll_down" -> {
                if (controls == null) needControls()
                else if (controls.scrollDown()) action.say.ifBlank { "Scroll kiya." }
                else "Scroll nahi hua."
            }
            "scroll_up" -> {
                if (controls == null) needControls()
                else if (controls.scrollUp()) action.say.ifBlank { "Scroll kiya." }
                else "Scroll nahi hua."
            }
            "tap_text" -> {
                if (action.text.lowercase() in listOf(
                        "that", "this", "it", "here", "there",
                        "yahan", "wahan", "ispar", "uspar", "ye", "wo"
                    )
                ) {
                    val ok = controls?.tapNormalized(500, 500) == true
                    return if (ok) "Click kar diya."
                    else "Arjun Controls on karo, phir click hoga."
                }
                if (controls == null) needControls()
                else if (controls.tapTextSearching(action.text)) {
                    action.say.ifBlank { "\"${action.text}\" dabaa diya." }
                } else "\"${action.text}\" screen par nahi mila."
            }
            "point_text" -> {
                if (controls == null) needControls()
                else if (controls.pointText(action.text)) {
                    action.say.ifBlank { "Ye raha \"${action.text}\", pointer dekho." }
                } else "\"${action.text}\" screen par nahi mila."
            }
            "tap" -> {
                if (controls == null) needControls()
                else if (controls.tapNormalized(action.x, action.y)) {
                    action.say.ifBlank { "Tap kar diya." }
                } else "Tap nahi hua."
            }
            "swipe" -> {
                if (controls == null) needControls()
                else if (controls.swipeNormalized(action.x, action.y, action.x2, action.y2)) {
                    action.say.ifBlank { "Swipe kar diya." }
                } else "Swipe nahi hua."
            }
            "type" -> {
                if (controls == null) needControls()
                else if (controls.typeText(action.text)) {
                    action.say.ifBlank { "Likh diya." }
                } else "Likhne ki jagah nahi mili. Pehle text box par tap karo."
            }
            "open_app" -> {
                val opened = controls?.openApp(action.text) ?: openAppFallback(action.text)
                if (opened != null) action.say.ifBlank { "$opened khol diya." }
                else "\"${action.text}\" naam ka app nahi mila."
            }
            "enter" -> {
                if (controls == null) needControls()
                else if (controls.pressEnter()) action.say.ifBlank { "Search kar diya." }
                else "Enter nahi hua."
            }
            "read_screen" -> controls?.readScreenAloud() ?: needControls()
            "search" -> {
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(action.text))
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    if (!launch(intent)) throw Exception("blocked")
                    "\"${action.text}\" search kar raha hoon."
                } catch (e: Exception) {
                    "Browser nahi khula."
                }
            }
            "scroll_left" -> {
                if (controls == null) needControls()
                else if (controls.scrollLeft()) action.say
                else "Scroll nahi hua."
            }
            "scroll_right" -> {
                if (controls == null) needControls()
                else if (controls.scrollRight()) action.say
                else "Scroll nahi hua."
            }
            "edit" -> {
                if (controls == null) needControls()
                else if (controls.editAction(action.text)) action.say
                else "Pehle text box par tap karo, phir ye hoga."
            }
            "delete_text" -> {
                if (controls == null) needControls()
                else if (controls.deleteText(action.text == "all")) {
                    action.say
                } else "Delete nahi hua. Text box select karo pehle."
            }
            "long_press_text" -> {
                if (controls == null) needControls()
                else if (action.text.lowercase() in listOf(
                        "that", "this", "here", "yahan")) {
                    if (controls.longPressNormalized(500, 500)) {
                        "Long press kar diya."
                    } else "Long press nahi hua."
                } else if (controls.longPressText(action.text)) {
                    "\"${action.text}\" long press kar diya."
                } else "\"${action.text}\" screen par nahi mila."
            }
            "double_tap_text" -> {
                if (controls == null) needControls()
                else if (controls.doubleTapText(action.text)) {
                    "\"${action.text}\" double tap kar diya."
                } else "\"${action.text}\" screen par nahi mila."
            }
            "date_now" -> {
                val fmt = java.text.SimpleDateFormat(
                    "EEEE, d MMMM yyyy", Locale("en", "IN")
                )
                "Aaj " + fmt.format(java.util.Date()) + " hai."
            }
            "help" -> "Main ye kar sakta hoon: app kholo, YouTube search, " +
                "scroll upar-neeche-left-right, click that, kisi button " +
                "ka naam bolkar tap, long press, type karo, copy-paste, " +
                "torch, volume, brightness, timer, alarm, note karo, " +
                "battery, time, screenshot, camera, WhatsApp message " +
                "confirm karke. Bolo, kya karu?"
            "read_notifications" -> {
                if (controls == null) needControls()
                else {
                    controls.global("notifications")
                    Thread.sleep(900)
                    controls.readScreenAloud()
                }
            }
            "torch" -> setTorch(action.text == "on", action.say)
            else -> action.say.ifBlank { "Ye command samajh nahi aaya." }
        }
        return if (speakResult) result else result
    }

    private fun openAppFallback(name: String): String? {
        val wanted = name.trim().lowercase()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (info in packageManager.queryIntentActivities(launcher, 0)) {
            val label = info.loadLabel(packageManager).toString()
            if (label.lowercase().contains(wanted) || wanted.contains(label.lowercase())) {
                val intent = packageManager
                    .getLaunchIntentForPackage(info.activityInfo.packageName)
                    ?: continue
                if (launch(intent)) return label
            }
        }
        return null
    }

    private fun setTorch(on: Boolean, say: String): String {
        return try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull { camId ->
                manager.getCameraCharacteristics(camId)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "Is phone mein torch nahi mila."
            manager.setTorchMode(id, on)
            torchOn = on
            say.ifBlank { if (on) "Torch on." else "Torch off." }
        } catch (e: Exception) {
            "Torch nahi chala."
        }
    }

    // ---------- lifecycle ----------

    fun shutdown(message: String) {
        wakeMode = false
        testMode = false
        Diag.listenState = "band"
        pendingStart?.let { main.removeCallbacks(it) }
        pendingStart = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) { /* ignore */ }
        hideOwnBubble()
        if (stopRequested && !isRunning) return
        stopRequested = true
        main.removeCallbacks(autoStop)
        main.post {
            try { recognizer?.cancel() } catch (e: Exception) { /* ignore */ }
            try { tts?.stop() } catch (e: Exception) { /* ignore */ }
        try {
            audioTrack?.pause(); audioTrack?.flush()
            audioTrack?.stop(); audioTrack?.release()
        } catch (e: Exception) { /* ignore */ }
        audioTrack = null
            ArjunaControlsService.instance?.hideAllOverlays()
            publish(message, false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopRequested = true
        Diag.listenState = "band (service destroy)"
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) { /* ignore */ }
        main.removeCallbacks(autoStop)
        try { recognizer?.destroy() } catch (e: Exception) { /* ignore */ }
        try { tts?.shutdown() } catch (e: Exception) { /* ignore */ }
        ArjunaControlsService.instance?.hideAllOverlays()
        publish("Session band hai.", false)
        if (instance === this) instance = null
        super.onDestroy()
    }

    // ---------- notification ----------

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                "arjuna_session", "Arjuna session",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows while Arjuna is listening or working."
            }
        )
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, SessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, "arjuna_session")
            .setContentTitle(
                if (wakeMode) "👂 Arjuna — bolo \"Arjuna\""
                else "🏹 Arjuna session chalu hai"
            )
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentIntent(openIntent)
            .addAction(
                Notification.Action.Builder(null, "■ Stop", stopIntent).build()
            )
            .setOngoing(true)
            .build()
    }
}
