package com.arjunaenterprises.arjuna

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import kotlin.math.sin

/**
 * Arjuna — free voice agent for Android.
 * Made by Dhananjay Misal (Arjuna Enterprises).
 *
 * Same idea as Joyride/Skydive (voice session, screen awareness, pointer,
 * tap/scroll/type, widget + Quick Settings tile, 10-minute sessions) but
 * the brain is free and fast: instant on-device commands first, optional
 * free-tier cloud key only for open-ended tasks. No ChatGPT Pro.
 */
class MainActivity : Activity() {

    companion object {
        const val EXTRA_AUTOSTART = "autostart"
        private const val REQ_PERMISSIONS = 42

        // Design language (researched from shipping voice/agent products):
        // matte black stage, warm off-white type, ONE signal saffron used
        // sparingly, graphite hairlines, restrained corners. No gradients,
        // no glow, no glass, no emoji chrome — that is what reads as
        // "AI generated".
        private val NAVY = Color.parseColor("#050505")
        private val CARD = Color.parseColor("#141414")
        private val CARD_SELECTED = Color.parseColor("#1E1526")
        private val STROKE = Color.parseColor("#262626")
        private val AMBER = Color.parseColor("#A855F7")
        private val AMBER_LIGHT = Color.parseColor("#C084FC")
        private val ORANGE = Color.parseColor("#EC4899")
        private val WHITE = Color.parseColor("#FAFAFA")
        private val MUTED = Color.parseColor("#A3A3A3")
        private val GREEN = Color.parseColor("#4ADE80")
        private val RED = Color.parseColor("#F87171")
    }

    private lateinit var statusView: TextView
    private lateinit var statusDot: View
    private lateinit var controlsView: TextView
    private lateinit var startButton: Button
    private lateinit var orb: GlassOrbView
    private lateinit var wave: WaveMeshView
    private lateinit var timerView: TextView
    private lateinit var permStatus: TextView
    private lateinit var sessionScreen: FrameLayout
    private lateinit var sessionWave: WaveMeshView
    private lateinit var sessionGlow: GlowView
    private lateinit var sessionTimer: TextView
    private lateinit var sessionStatus: TextView
    private var sessionStartMs = 0L
    private lateinit var keyField: EditText
    private lateinit var modelField: EditText
    private lateinit var urlField: EditText
    private lateinit var urlLabel: TextView
    private lateinit var keyRow: LinearLayout
    private val brainRows = ArrayList<Pair<LinearLayout, TextView>>()
    private var pulseAnimator: ObjectAnimator? = null
    private var pendingAutostart = false
    private var pendingCommand: String? = null
    private var pendingWakeStart = false
    private lateinit var wakeButton: Button
    private lateinit var diagView: TextView
    private var sessionScreenDismissed = false

    private val brains = listOf(
        Triple(Prefs.BRAIN_OFFLINE, "Offline brain — sabse fast",
            "Koi key nahi, koi account nahi. App kholo, search, tap, scroll, type — sab turant, phone par hi."),
        Triple(Prefs.BRAIN_GEMINI, "Gemini free key",
            "Mushkil multi-step kaam ke liye. Direct commands phir bhi turant phone par chalenge."),
        Triple(Prefs.BRAIN_GROQ, "Groq free key",
            "Fast vision model, free tier."),
        Triple(Prefs.BRAIN_OPENROUTER, "OpenRouter free model",
            ":free model, roz ki free limit ke saath."),
        Triple(Prefs.BRAIN_CUSTOM, "Apna PC / Ultravox server",
            "Ollama jaise local model ka address (same Wi-Fi). Bilkul free.")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One-time: Hinglish commands recognise far better in hi-IN.
        val prefs = getSharedPreferences("arjuna", MODE_PRIVATE)
        if (!prefs.getBoolean("lang_hi_v13", false)) {
            Prefs.setLanguage(this, "hi-IN")
            prefs.edit().putBoolean("lang_hi_v13", true).apply()
        }
        if (!prefs.getBoolean("lang_en_v16", false)) {
            // Misal speaks English commands; Hindi captions confused.
            Prefs.setLanguage(this, "en-IN")
            prefs.edit().putBoolean("lang_en_v16", true).apply()
        }
        if (!prefs.getBoolean("earcon_off_v14", false)) {
            Prefs.setEarcons(this, false)
            prefs.edit().putBoolean("earcon_off_v14", true).apply()
        }
        setContentView(buildUi())
        Diag.load(this)
        SessionService.statusListener = { status, running ->
            runOnUiThread {
                refreshStatus(status)
                wave.active = running
                orb.active = running
                if (::diagView.isInitialized) diagView.text = diagText()
            }
        }
        refreshAll()
        if (intent?.getBooleanExtra(EXTRA_AUTOSTART, false) == true) {
            pendingAutostart = true
            ensurePermissionsThenStart()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTOSTART, false)) {
            pendingAutostart = true
            ensurePermissionsThenStart()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
        maybeArmWakeWord()
    }

    /**
     * V22: "Arjuna" wake word is ON by default. When the app is
     * opened and mic permission is already granted, arm wake
     * listening automatically — no button tap needed. The toggle
     * in Language + Shortcuts turns it off for good.
     */
    private fun maybeArmWakeWord() {
        if (!Prefs.wakeWordEnabled(this)) return
        if (SessionService.isRunning || pendingAutostart) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) return
        try {
            SessionService.startWakeWord(this)
        } catch (e: Exception) { /* foreground rules; toggle retries */ }
    }

    private fun wakeButtonLabel(): String =
        if (Prefs.wakeWordEnabled(this)) {
            "Bolo: \"Arjuna\" wake word: ON  →"
        } else "Bolo: \"Arjuna\" wake word: OFF  →"

    override fun onDestroy() {
        SessionService.statusListener = null
        pulseAnimator?.cancel()
        super.onDestroy()
    }

    // ---------- animated hero views ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun text(
        s: String, size: Float = 15f, color: Int = WHITE, bold: Boolean = false
    ) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.18f)
    }

    private fun cardBackground(selected: Boolean = false) =
        GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(if (selected) CARD_SELECTED else CARD)
            setStroke(dp(1), if (selected) AMBER else STROKE)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = cardBackground()
        elevation = 0f
        layoutTransition = android.animation.LayoutTransition().apply {
            enableTransitionType(android.animation.LayoutTransition.CHANGING)
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) }
    }

    private fun sectionTitle(s: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(this@MainActivity).apply {
                setBackgroundColor(STROKE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                ).apply { bottomMargin = dp(12) }
            })
            addView(text(s, 12f, MUTED, bold = true).apply {
                typeface = Typeface.MONOSPACE
                letterSpacing = 0.14f
            })
        }

    private fun pressAnimation(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.985f).scaleY(0.985f)
                        .setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(160)
                        .setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
    }

    private fun primaryButton(label: String): Button = Button(this).apply {
        text = label
        textSize = 18f
        setTextColor(NAVY)
        setTypeface(typeface, Typeface.BOLD)
        val bg = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.parseColor("#7C3AED"),
                Color.parseColor("#C026D3"),
                Color.parseColor("#EC4899")
            )
        ).apply { cornerRadius = dp(28).toFloat() }
        background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), bg, null
        )
        elevation = 0f
        setPadding(dp(16), dp(16), dp(16), dp(16))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(64)
        ).apply { topMargin = dp(12) }
        pressAnimation(this)
    }

    private fun ghostButton(label: String): Button = Button(this).apply {
        text = label
        textSize = 14f
        setTextColor(WHITE)
        val bg = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), STROKE)
        }
        background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(70, 168, 85, 247)), bg, null
        )
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(9) }
        pressAnimation(this)
    }

    private fun input(hintText: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 15f
            if (password) {
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor("#0E0E0D"))
                setStroke(dp(1), STROKE)
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(9) }
        }

    private fun chip(label: String, command: String): TextView =
        text(label, 12.5f, WHITE, bold = false).apply {
            val bg = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#1C1C1E"))
                setStroke(dp(1), STROKE)
            }
            background = RippleDrawable(
                ColorStateList.valueOf(Color.argb(70, 168, 85, 247)), bg, null
            )
            setPadding(dp(14), dp(9), dp(14), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8) }
            isClickable = true
            pressAnimation(this)
            setOnClickListener { ensurePermissionsThenStart(command) }
        }

    // ---------- build ----------

    private fun buildUi(): View {
        val animatedChildren = ArrayList<View>()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(30))
            setBackgroundColor(NAVY)
        }

        // Hero — modern AI assistant home: top bar, fluid orb,
        // greeting, suggestion chips, composer with gradient mic.
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, dp(4))
        }
        fun circleButton(label: String): TextView =
            text(label, 17f, WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#1C1C1E"))
                    setStroke(dp(1), STROKE)
                }
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        topBar.addView(circleButton("☰"))
        val titlePill = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#1C1C1E"))
                setStroke(dp(1), STROKE)
            }
            setPadding(dp(20), dp(7), dp(20), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(14); rightMargin = dp(14)
            }
        }
        titlePill.addView(text("✦  Arjun", 16f, WHITE, bold = true)
            .apply { gravity = Gravity.CENTER })
        titlePill.addView(text("Arjun Assistant · Made by Dhananjay Misal",
            10.5f, MUTED).apply { gravity = Gravity.CENTER })
        val spacer1 = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, 1, 1f
            )
        }
        val spacer2 = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, 1, 1f
            )
        }
        topBar.addView(spacer1)
        topBar.addView(titlePill)
        topBar.addView(spacer2)
        topBar.addView(circleButton("🔊").apply {
            setOnClickListener {
                SessionService.start(this@MainActivity, "battery kitni hai")
            }
        })
        hero.addView(topBar)

        orb = GlassOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(252), dp(252))
                .apply { topMargin = dp(18) }
        }
        hero.addView(orb)
        hero.addView(text("Hi, I'm Arjun!", 17f, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        hero.addView(text("How can I help\nyou today?", 34f, WHITE,
            bold = true).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.08f)
            setPadding(0, dp(4), 0, 0)
        })
        wave = WaveMeshView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64)
            ).apply { topMargin = dp(10) }
        }
        hero.addView(wave)
        timerView = text("", 20f, WHITE).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        }
        hero.addView(timerView)
        // Session timer, like the voice screen in the reference.
        val timerHandler = android.os.Handler(mainLooper)
        val timerTick = object : Runnable {
            override fun run() {
                if (SessionService.isRunning && sessionStartMs > 0) {
                    val secs = (System.currentTimeMillis() -
                        sessionStartMs) / 1000
                    val label = String.format(
                        "%02d:%02d", secs / 60, secs % 60
                    )
                    timerView.text = label
                    if (::sessionTimer.isInitialized) {
                        sessionTimer.text = label
                    }
                } else {
                    timerView.text = ""
                }
                timerHandler.postDelayed(this, 500)
            }
        }
        timerHandler.post(timerTick)

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#1C1C1E"))
                setStroke(dp(1), STROKE)
            }
            setPadding(dp(14), dp(7), dp(14), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        statusDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(GREEN)
            }
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9))
                .apply { rightMargin = dp(8) }
        }
        controlsView = text("", 13f, WHITE, bold = true)
        pill.addView(statusDot)
        pill.addView(controlsView)
        hero.addView(pill)
        statusView = text(SessionService.statusText, 14.5f, MUTED)
            .apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), 0)
            }
        hero.addView(statusView)

        // Suggestion chips, two scrolling rows like the reference.
        val chipSets = listOf(
            listOf(
                "✦ Incognito tab" to
                    "go on google and switch to incognito tab",
                "▶ YouTube search" to "open youtube and search tech news",
                "◷ Timer" to "10 minute ka timer lagao",
                "✎ Notes" to "mere notes sunao"
            ),
            listOf(
                "👁 Screen padho" to "screen padho",
                "⚡ Battery" to "battery kitni hai",
                "💬 WhatsApp" to "whatsapp kholo",
                "🔦 Torch" to "torch on"
            )
        )
        chipSets.forEach { set ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(12), 0, 0)
            }
            set.forEach { (label, command) ->
                row.addView(chip(label, command))
            }
            hero.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                addView(row)
            })
        }

        // Composer: + , message field, gradient mic button.
        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(32).toFloat()
                setColor(Color.parseColor("#1C1C1E"))
                setStroke(dp(1), STROKE)
            }
            setPadding(dp(8), dp(7), dp(7), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        composer.addView(circleButton("+").apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        })
        val commandField = EditText(this).apply {
            hint = "Message ya bolo…"
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 15.5f
            background = null
            setPadding(dp(12), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                val cmd = text.toString().trim()
                if (cmd.isNotEmpty()) {
                    text.clear()
                    ensurePermissionsThenStart(cmd)
                }
                true
            }
        }
        composer.addView(commandField)
        startButton = Button(this).apply {
            text = "🎤"
            textSize = 19f
            setTextColor(WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#7C3AED"),
                    Color.parseColor("#DB2777"),
                    Color.parseColor("#F43F5E")
                )
            ).apply { shape = GradientDrawable.OVAL }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            setOnClickListener {
                val cmd = commandField.text.toString().trim()
                when {
                    cmd.isNotEmpty() -> {
                        commandField.text.clear()
                        ensurePermissionsThenStart(cmd)
                    }
                    SessionService.wakeArmed -> {
                        // Wake listening is on: tap = talk now.
                        pendingAutostart = true
                        ensurePermissionsThenStart()
                    }
                    SessionService.isRunning -> {
                        SessionService.stop(this@MainActivity)
                        refreshAll()
                    }
                    else -> {
                        pendingAutostart = true
                        ensurePermissionsThenStart()
                    }
                }
            }
        }
        pressAnimation(startButton)
        composer.addView(startButton)
        hero.addView(composer)
        hero.addView(text(
            "Bas bolo \"Arjuna\" — phir command. Ya mic dabao. " +
                "Beech mein \"stop\" bol kar rok bhi sakte ho.",
            12.5f, MUTED
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(6))
        })
        root.addView(hero)
        animatedChildren.add(hero)

        // Permission wizard — everything Arjun needs, one place.
        val permCard = card()
        permCard.addView(sectionTitle("SETUP — 4 PERMISSIONS"))
        permStatus = text("", 14f, WHITE).apply {
            setPadding(0, dp(8), 0, dp(2))
            setLineSpacing(0f, 1.35f)
        }
        permCard.addView(permStatus)
        val micBtn = ghostButton("1 · Microphone permission  →")
        micBtn.setOnClickListener {
            requestPermissions(
                arrayOf(android.Manifest.permission.RECORD_AUDIO),
                REQ_PERMISSIONS
            )
        }
        permCard.addView(micBtn)
        val overlayBtn = ghostButton("2 · Dusre apps ke upar dikhao (Overlay)  →")
        overlayBtn.setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        permCard.addView(overlayBtn)
        val accessBtn2 = ghostButton("3 · Arjun Controls (Accessibility)  →")
        accessBtn2.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                toast("Settings nahi khula.")
            }
        }
        permCard.addView(accessBtn2)
        val appSettingsBtn = ghostButton("4 · iQOO/vivo: Autostart + Battery unrestricted  →")
        appSettingsBtn.setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                toast("Settings nahi khula.")
            }
        }
        permCard.addView(appSettingsBtn)
        permCard.addView(text(
            "iQOO par: App info → Permissions mein Mic allow karo, " +
                "\"Display over other apps\" on karo, Autostart on aur " +
                "Battery ko Unrestricted rakho — warna phone Arjun ko " +
                "background mein band kar deta hai. Accessibility mein " +
                "Arjun Controls na mile toh App info → ⋮ → " +
                "Allow restricted settings.",
            13f, MUTED
        ).apply { setPadding(0, dp(10), 0, 0) })
        root.addView(permCard)
        animatedChildren.add(permCard)

        // V23 Diagnostics — exact failure, screenshot-able.
        val diagCard = card()
        diagCard.addView(sectionTitle("DIAGNOSTICS — PROBLEM YAHAN DIKHEGA"))
        diagView = text(diagText(), 13.5f, WHITE).apply {
            setPadding(0, dp(9), 0, dp(2))
            setLineSpacing(0f, 1.4f)
            typeface = Typeface.MONOSPACE
        }
        diagCard.addView(diagView)
        val testButton = primaryButton("🧪 Test sunna — 5 second bolo")
        testButton.setOnClickListener {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                    arrayOf(Manifest.permission.RECORD_AUDIO),
                    REQ_PERMISSIONS)
                toast("Pehle mic permission do, phir Test sunna dabao.")
            } else {
                SessionService.startTest(this)
                toast("Bolo: YouTube kholo")
            }
        }
        diagCard.addView(testButton)
        val refreshDiag = ghostButton("Diagnostics refresh karo  →")
        refreshDiag.setOnClickListener {
            Diag.load(this)
            diagView.text = diagText()
            refreshAll()
        }
        diagCard.addView(refreshDiag)
        val batteryBtn = ghostButton(
            "Battery unrestricted karo (iQOO zaroori)  →")
        batteryBtn.setOnClickListener {
            try {
                startActivity(Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")))
                } catch (e2: Exception) { toast("Settings nahi khula.") }
            }
        }
        diagCard.addView(batteryBtn)
        diagCard.addView(text(
            "Problem ho toh is card ka screenshot bhejo — exact " +
                "error yahin likha aayega.", 12.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, 0) })
        root.addView(diagCard)
        animatedChildren.add(diagCard)

        // App access
        val accessCard = card()
        accessCard.addView(sectionTitle("01 — APP ACCESS"))
        accessCard.addView(text(
            "Arjuna ko screen padhne aur tap karne ke liye Accessibility " +
                "mein \"Arjuna Controls\" on karo. Samsung: Accessibility → " +
                "Installed apps → Arjuna Controls. Block ho toh App info → " +
                "⋮ → Allow restricted settings.",
            14f, MUTED
        ).apply { setPadding(0, dp(8), 0, 0) })
        val accessButton = ghostButton("Enable app access  →")
        accessButton.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                toast("Settings nahi khula.")
            }
        }
        accessCard.addView(accessButton)
        root.addView(accessCard)
        animatedChildren.add(accessCard)

        // Brain picker (selectable cards)
        val brainCard = card()
        brainCard.addView(sectionTitle("02 — BRAIN (SAB FREE)"))
        brainCard.addView(text(
            "Direct commands har brain mein turant phone par chalte hain. " +
                "Cloud sirf mushkil kaam ke liye hai.",
            13.5f, MUTED
        ).apply { setPadding(0, dp(7), 0, dp(4)) })
        brains.forEach { (id, title, desc) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = cardBackground()
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(9) }
                pressAnimation(this)
                setOnClickListener {
                    Prefs.setBrain(this@MainActivity, id)
                    refreshBrainSelection()
                    refreshBrainFields()
                }
            }
            val dot = text(
                String.format("%02d", brainRows.size + 1), 13f, MUTED
            ).apply {
                typeface = Typeface.MONOSPACE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(12) }
            }
            val labels = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            labels.addView(text(title, 15f, WHITE, bold = true))
            labels.addView(text(desc, 13f, MUTED)
                .apply { setPadding(0, dp(2), 0, 0) })
            row.addView(dot)
            row.addView(labels)
            brainRows.add(row to dot)
            brainCard.addView(row)
        }

        keyRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keyField = input("Apni free API key yahan daalo", password = true)
        modelField = input("Model naam")
        urlLabel = text("Local server address", 13f, MUTED)
        urlField = input("http://192.168.1.10:11434/v1")
        val getKeyButton = ghostButton("Free key kahan milegi?  →")
        getKeyButton.setOnClickListener { openFreeKeyPage() }
        val saveButton = primaryButton("Save brain settings")
        saveButton.setOnClickListener { saveBrainSettings() }
        keyRow.addView(keyField)
        keyRow.addView(text("Model (free model badle toh yahan badal do)",
            13f, MUTED).apply { setPadding(0, dp(11), 0, 0) })
        keyRow.addView(modelField)
        keyRow.addView(urlLabel.apply { setPadding(0, dp(11), 0, 0) })
        keyRow.addView(urlField)
        keyRow.addView(getKeyButton)
        keyRow.addView(saveButton)
        brainCard.addView(keyRow)
        root.addView(brainCard)
        animatedChildren.add(brainCard)

        // Language + shortcuts
        val moreCard = card()
        moreCard.addView(sectionTitle("03 — LANGUAGE + SHORTCUTS"))
        val languages = listOf(
            "en-IN" to "English (India) + Hinglish",
            "hi-IN" to "हिंदी (Hindi)",
            "mr-IN" to "मराठी (Marathi)"
        )
        val adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item,
            languages.map { it.second }
        ) {
            override fun getView(
                position: Int, convertView: View?, parent: ViewGroup
            ): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(WHITE)
                v.textSize = 15f
                return v
            }
        }.apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val spinner = Spinner(this).apply {
            this.adapter = adapter
            setSelection(
                languages.indexOfFirst { it.first == Prefs.language(this@MainActivity) }
                    .coerceAtLeast(0)
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor("#0E0E0D"))
                setStroke(dp(1), STROKE)
            }
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(10) }
        }
        spinner.setOnItemSelectedListener(object :
            android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: View?,
                position: Int, id: Long
            ) {
                Prefs.setLanguage(this@MainActivity, languages[position].first)
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })
        moreCard.addView(spinner)
        val tileButton = ghostButton("Quick Settings mein Arjun add karo  →")
        tileButton.setOnClickListener { requestTile() }
        val widgetButton = ghostButton("Home screen widget add karo  →")
        widgetButton.setOnClickListener { requestWidget() }
        moreCard.addView(tileButton)
        moreCard.addView(widgetButton)
        val micOk = checkSelfPermission(
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val overlayOk = android.provider.Settings.canDrawOverlays(this)
        val controlsOk = ArjunaControlsService.isEnabled(this)
        moreCard.addView(text(
            "Health check — Mic: " + (if (micOk) "OK" else "BAND") +
                " · Controls: " + (if (controlsOk) "OK" else "OFF") +
                " · Overlay: " + (if (overlayOk) "OK" else "OFF"),
            13.5f, MUTED
        ).apply { setPadding(0, dp(12), 0, 0) })
        if (!overlayOk) {
            val overlayButton = ghostButton("Overlay permission do  →")
            overlayButton.setOnClickListener {
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:$packageName")
                        )
                    )
                } catch (e: Exception) {
                    toast("Settings nahi khula.")
                }
            }
            moreCard.addView(overlayButton)
        }
        val floatingButton = ghostButton(
            if (Prefs.floatingOrb(this)) {
                "Floating orb (har screen par): ON  →"
            } else "Floating orb (har screen par): OFF  →"
        )
        floatingButton.setOnClickListener {
            val next = !Prefs.floatingOrb(this)
            Prefs.setFloatingOrb(this, next)
            floatingButton.text = if (next) {
                "Floating orb (har screen par): ON  →"
            } else "Floating orb (har screen par): OFF  →"
            if (!next) ArjunaControlsService.instance?.hideBubble()
        }
        moreCard.addView(floatingButton)
        val micTestButton = ghostButton("Mic test — bolo, text dikhega  →")
        micTestButton.setOnClickListener {
            ensurePermissionsThenStart()
        }
        moreCard.addView(micTestButton)
        wakeButton = ghostButton(wakeButtonLabel())
        wakeButton.setOnClickListener {
            val next = !Prefs.wakeWordEnabled(this)
            Prefs.setWakeWordEnabled(this, next)
            wakeButton.text = wakeButtonLabel()
            if (next) {
                if (checkSelfPermission(
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED) {
                    if (!SessionService.isRunning) {
                        SessionService.startWakeWord(this)
                    }
                    toast("ON hai. Bas bolo \"Arjuna\", " +
                        "main jaag jaunga.")
                } else {
                    pendingWakeStart = true
                    requestPermissions(
                        arrayOf(Manifest.permission.RECORD_AUDIO),
                        REQ_PERMISSIONS
                    )
                }
            } else {
                SessionService.stopWakeWord(this)
                toast("Wake word OFF. Ab mic dabakar hi chalega.")
            }
        }
        moreCard.addView(wakeButton)
        moreCard.addView(text(
            "Bolo: \"Arjuna\" — phir command, jaise \"Arjuna, " +
                "YouTube kholo\". \"Arjun\" / \"Hey Arjun\" bhi " +
                "chalega. Ye default ON hai; mic sunta rehta hai isliye " +
                "battery zyada lagegi. Upar wale button se kabhi bhi " +
                "OFF kar sakte ho, ya notification mein Stop dabao.",
            12.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, 0) })
        root.addView(moreCard)
        animatedChildren.add(moreCard)

        // Voice — audible controls
        val voiceCard = card()
        voiceCard.addView(sectionTitle("04 — AWAAZ (VOICE)"))
        voiceCard.addView(text(
            "Arjuna ki awaaz ki speed aur pitch. Test karke suno.",
            13.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, dp(4)) })
        fun voiceSlider(
            label: String, value: Float, min: Float, max: Float,
            onChange: (Float) -> Unit
        ): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            val valueText = text(
                "$label  ${String.format("%.2f", value)}x", 13f, WHITE
            ).apply { typeface = Typeface.MONOSPACE }
            row.addView(valueText)
            val slider = android.widget.SeekBar(this).apply {
                this.max = 100
                progress = ((value - min) / (max - min) * 100).toInt()
                progressTintList =
                    android.content.res.ColorStateList.valueOf(AMBER)
                thumbTintList =
                    android.content.res.ColorStateList.valueOf(WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setOnSeekBarChangeListener(object :
                    android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: android.widget.SeekBar?, progress: Int,
                        fromUser: Boolean
                    ) {
                        val v = min + (max - min) * progress / 100f
                        valueText.text =
                            "$label  ${String.format("%.2f", v)}x"
                        onChange(v)
                    }
                    override fun onStartTrackingTouch(
                        bar: android.widget.SeekBar?
                    ) {}
                    override fun onStopTrackingTouch(
                        bar: android.widget.SeekBar?
                    ) {}
                })
            }
            row.addView(slider)
            return row
        }
        voiceCard.addView(voiceSlider(
            "SPEED", Prefs.voiceRate(this), 0.7f, 1.5f
        ) { Prefs.setVoiceRate(this, it) })
        voiceCard.addView(voiceSlider(
            "PITCH", Prefs.voicePitch(this), 0.7f, 1.4f
        ) { Prefs.setVoicePitch(this, it) })
        val replyButton = ghostButton(
            if (Prefs.replyAfterCommand(this)) {
                "Command ke baad reply: ON  →"
            } else "Command ke baad reply: OFF  →"
        )
        replyButton.setOnClickListener {
            val next = !Prefs.replyAfterCommand(this)
            Prefs.setReplyAfterCommand(this, next)
            replyButton.text = if (next) {
                "Command ke baad reply: ON  →"
            } else "Command ke baad reply: OFF  →"
        }
        voiceCard.addView(replyButton)
        voiceCard.addView(text(
            "OFF matlab command ke baad Arjuna kuch bolega nahi — " +
                "sirf kaam karega aur turant sunega.",
            12.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, dp(4)) })
        val realisticButton = ghostButton(
            if (Prefs.realisticVoice(this)) {
                "Realistic human voice: ON  →"
            } else "Realistic human voice: OFF  →"
        )
        realisticButton.setOnClickListener {
            val next = !Prefs.realisticVoice(this)
            Prefs.setRealisticVoice(this, next)
            realisticButton.text = if (next) {
                "Realistic human voice: ON  →"
            } else "Realistic human voice: OFF  →"
        }
        voiceCard.addView(realisticButton)
        voiceCard.addView(text(
            "Gemini ki human voice, tumhari free key se. Key na ho toh " +
                "phone ki voice chalegi.",
            12.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, dp(4)) })
        val voiceNameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        listOf("Charon", "Puck", "Kore", "Sulafat").forEachIndexed {
                index, name ->
            val chipView = text(name, 13f, WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(11), dp(6), dp(11))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(
                        if (Prefs.ttsVoice(this@MainActivity) == name) {
                            Color.argb(52, 168, 85, 247)
                        } else Color.parseColor("#0E0E0D")
                    )
                    setStroke(
                        dp(1),
                        if (Prefs.ttsVoice(this@MainActivity) == name) {
                            AMBER
                        } else STROKE
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { if (index < 3) rightMargin = dp(8) }
                setOnClickListener {
                    Prefs.setTtsVoice(this@MainActivity, name)
                    SessionService.start(
                        this@MainActivity, "battery kitni hai"
                    )
                }
            }
            pressAnimation(chipView)
            voiceNameRow.addView(chipView)
        }
        voiceCard.addView(voiceNameRow)
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        listOf(
            Triple("Deep Jarvis", 0.95f, 0.72f),
            Triple("Natural", 1.05f, 1.0f),
            Triple("Bright", 1.1f, 1.25f)
        ).forEachIndexed { index, (label, rate, pitch) ->
            val preset = text(label, 13f, WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.parseColor("#0E0E0D"))
                    setStroke(dp(1), STROKE)
                }
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { if (index < 2) rightMargin = dp(8) }
                setOnClickListener {
                    Prefs.setVoiceRate(this@MainActivity, rate)
                    Prefs.setVoicePitch(this@MainActivity, pitch)
                    SessionService.instance?.applyVoiceSettings()
                    SessionService.start(
                        this@MainActivity, "battery kitni hai"
                    )
                }
            }
            pressAnimation(preset)
            presetRow.addView(preset)
        }
        voiceCard.addView(presetRow)
        voiceCard.addView(text(
            "RVC-style voice presets, bina model ke. Asli RVC ko alag " +
                "voice model file chahiye hoti hai; Ultravox ka hosted " +
                "version paid hai, isliye Arjuna mein Ultravox sirf apne " +
                "PC server se chalega (Brain 05).",
            12.5f, MUTED
        ).apply { setPadding(0, dp(10), 0, 0) })
        val voiceTest = ghostButton("Awaaz test karo  →")
        voiceTest.setOnClickListener {
            SessionService.start(this, "battery kitni hai")
        }
        voiceCard.addView(voiceTest)
        val earconButton = ghostButton(
            if (Prefs.earcons(this)) "Sunne ki beep: ON  →"
            else "Sunne ki beep: OFF  →"
        )
        earconButton.setOnClickListener {
            val next = !Prefs.earcons(this)
            Prefs.setEarcons(this, next)
            earconButton.text =
                if (next) "Sunne ki beep: ON  →" else "Sunne ki beep: OFF  →"
        }
        voiceCard.addView(earconButton)
        root.addView(voiceCard)
        animatedChildren.add(voiceCard)

        // Features grid — tap a tile, Arjuna does it
        val featureCard = card()
        featureCard.addView(sectionTitle("05 — FEATURES (TAP KARO)"))
        featureCard.addView(text(
            "Sab free, sab phone par. Ya bas bol do.",
            13.5f, MUTED
        ).apply { setPadding(0, dp(8), 0, dp(10)) })
        val features = listOf(
            "Incognito tab" to "go on google and switch to incognito tab",
            "Timer 10 min" to "10 minute ka timer lagao",
            "Battery" to "battery kitni hai",
            "Time" to "time kya hai",
            "Volume up" to "volume up karo",
            "Notes sunao" to "mere notes sunao",
            "Screen padho" to "screen padho",
            "Torch" to "torch on karo"
        )
        var featureRow: LinearLayout? = null
        features.forEachIndexed { index, (label, command) ->
            if (index % 2 == 0) {
                featureRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                featureCard.addView(featureRow)
            }
            val tile = text(label, 14f, WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(16), dp(10), dp(16))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.parseColor("#0E0E0D"))
                    setStroke(dp(1), STROKE)
                }
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply {
                    if (index % 2 == 0) rightMargin = dp(8)
                }
                setOnClickListener {
                    SessionService.start(this@MainActivity, command)
                }
            }
            pressAnimation(tile)
            featureRow?.addView(tile)
        }
        root.addView(featureCard)
        animatedChildren.add(featureCard)

        // Recent commands — one tap replay
        val history = Prefs.history(this)
        if (history.isNotEmpty()) {
            val recentCard = card()
            recentCard.addView(sectionTitle("06 — RECENT COMMANDS"))
            val chipRow = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(10), 0, 0)
            }
            history.take(6).forEach { command ->
                chipRow.addView(chip(command.take(42), command).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                })
            }
            recentCard.addView(chipRow)
            root.addView(recentCard)
            animatedChildren.add(recentCard)
        }

        // Help + privacy
        val helpCard = card()
        helpCard.addView(sectionTitle("KAISE BOLO"))
        helpCard.addView(text(
            "Turant (bina AI wait):\n" +
                "• \"Open YouTube and search tech news\"\n" +
                "• \"WhatsApp kholo\" · \"Settings dabao\" · \"Scroll down\"\n" +
                "• \"Type hello\" · \"Screen padho\" · \"Torch on\" · \"Stop\"\n\n" +
                "Mushkil kaam (cloud brain): pura task bolo, Arjuna " +
                "screen dekh-dekh kar step-by-step karega.\n\n" +
                "Session ki koi time limit nahi — jab tak tum Stop na " +
                "karo. Beech mein \"stop\" ya naya command bol kar " +
                "interrupt bhi kar sakte ho.",
            14f, MUTED
        ).apply { setPadding(0, dp(9), 0, 0) })
        helpCard.addView(sectionTitle("PRIVACY — SACH BAAT")
            .apply { setPadding(0, dp(16), 0, 0) })
        helpCard.addView(text(
            "Direct commands mein screen kahin nahi jaati. Cloud mode " +
                "mein, sirf session ke dauraan, screenshot + screen text " +
                "tumhare provider ko jaata hai — Arjuna ka koi server " +
                "nahi. Key phone mein encrypted. Password/OTP/UPI PIN " +
                "kabhi nahi, payment/delete se pehle tumhari permission.",
            14f, MUTED
        ).apply { setPadding(0, dp(9), 0, 0) })
        root.addView(helpCard)
        animatedChildren.add(helpCard)

        root.addView(text(
            "ARJUNA v3.7 — MADE BY DHANANJAY MISAL\n" +
                "Independent app. Not affiliated with OpenAI.",
            13f, MUTED
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })

        // Staggered entrance: fade + rise, one card after another.
        animatedChildren.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(22).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 45L)
                .setDuration(460)
                .setInterpolator(
                    android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
                )
                .start()
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(NAVY)
            isFillViewport = true
            addView(root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        val frame = FrameLayout(this).apply {
            setBackgroundColor(NAVY)
            addView(scroll, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        sessionScreen = buildSessionScreen()
        sessionScreen.visibility = View.GONE
        frame.addView(sessionScreen, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        return frame
    }

    // ---------- state ----------

    private fun diagText(): String {
        fun yn(b: Boolean) = if (b) "✓ ON" else "✗ BAND"
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= 33) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val overlay = Settings.canDrawOverlays(this)
        val controls = ArjunaControlsService.isEnabled(this)
        val controlsLive = ArjunaControlsService.instance != null
        val recog = try {
            android.speech.SpeechRecognizer
                .isRecognitionAvailable(this)
        } catch (e: Exception) { false }
        val onDevice = if (Build.VERSION.SDK_INT >= 31) {
            try {
                android.speech.SpeechRecognizer
                    .isOnDeviceRecognitionAvailable(this)
            } catch (e: Exception) { false }
        } else false
        val batteryOk = try {
            getSystemService(android.os.PowerManager::class.java)
                .isIgnoringBatteryOptimizations(packageName)
        } catch (e: Exception) { false }
        val pm = packageManager
        val version = try {
            pm.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) { "?" }
        return "Version: $version\n" +
            "Phone: ${Build.MANUFACTURER} ${Build.MODEL} " +
            "Android ${Build.VERSION.RELEASE}\n" +
            "Mic permission: ${yn(mic)}\n" +
            "Notifications: ${yn(notif)}\n" +
            "Overlay: ${yn(overlay)}\n" +
            "Arjun Controls: ${yn(controls)} " +
            "(live: ${yn(controlsLive)})\n" +
            "Battery unrestricted: ${yn(batteryOk)}\n" +
            "Voice recognizer: ${yn(recog)} " +
            "(on-device: ${yn(onDevice)})\n" +
            "Language: ${Prefs.language(this)} " +
            "(use ho raha: ${Diag.languageUsed})\n" +
            "Wake word setting: ${yn(Prefs.wakeWordEnabled(this))} " +
            "armed: ${yn(SessionService.wakeArmed)}\n" +
            "Session running: ${yn(SessionService.isRunning)}\n" +
            "Listen state: ${Diag.listenState}\n" +
            "Engine restarts: ${Diag.restartCount}\n" +
            "Last suna: ${Diag.lastHeard}\n" +
            "Last command: ${Diag.lastCommand}\n" +
            "Last result: ${Diag.lastResult}\n" +
            "Last error: ${Diag.lastError}"
    }

    private fun refreshAll() {
        val enabled = ArjunaControlsService.isEnabled(this)
        controlsView.text = if (enabled) {
            "Arjuna Controls ON"
        } else {
            "Arjuna Controls OFF — neeche se on karo"
        }
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (enabled) GREEN else RED)
        }
        if (::permStatus.isInitialized) {
            val mic = checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val overlay = android.provider.Settings.canDrawOverlays(this)
            permStatus.text =
                (if (mic) "✓" else "✗") + " Microphone\n" +
                (if (overlay) "✓" else "✗") +
                " Overlay (dusre apps ke upar orb)\n" +
                (if (enabled) "✓" else "✗") +
                " Arjun Controls (tap/scroll/type)"
        }
        if (::wakeButton.isInitialized) {
            wakeButton.text = wakeButtonLabel()
        }
        if (::diagView.isInitialized) diagView.text = diagText()
        refreshStatus(SessionService.statusText)
        wave.active = SessionService.isRunning
        orb.active = SessionService.isRunning
        refreshBrainSelection()
        refreshBrainFields()
    }

    /**
     * Voice screen like the reference's third picture: waveform mesh
     * up top, timer in the middle, animated Jarvis glow rising from
     * the bottom with rings around the mic, pause left, close right.
     */
    private fun buildSessionScreen(): FrameLayout {
        val screen = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        sessionGlow = GlowView(this)
        screen.addView(sessionGlow, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        fun circle(label: String, size: Int): TextView =
            text(label, 18f, WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(70, 255, 255, 255))
                    setStroke(dp(1), Color.argb(90, 255, 255, 255))
                }
                layoutParams = FrameLayout.LayoutParams(dp(size), dp(size))
            }
        val back = circle("←", 46).apply {
            (layoutParams as FrameLayout.LayoutParams).apply {
                gravity = Gravity.TOP or Gravity.START
                topMargin = dp(20); leftMargin = dp(18)
            }
            setOnClickListener {
                sessionScreenDismissed = true
                sessionScreen.visibility = View.GONE
            }
        }
        screen.addView(back)
        val dots = circle("⋮", 46).apply {
            (layoutParams as FrameLayout.LayoutParams).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(20); rightMargin = dp(18)
            }
        }
        screen.addView(dots)

        sessionWave = WaveMeshView(this)
        screen.addView(sessionWave, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(190)
        ).apply {
            gravity = Gravity.TOP
            topMargin = dp(120)
        })
        val sessionOrb = GlassOrbView(this)
        screen.addView(sessionOrb, FrameLayout.LayoutParams(
            dp(215), dp(215)
        ).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(120)
        })
        sessionTimer = text("00:00", 30f, WHITE).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        }
        screen.addView(sessionTimer, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(235)
        })
        sessionStatus = text("", 15f, Color.parseColor("#E9D5FF")).apply {
            gravity = Gravity.CENTER
            setPadding(dp(28), 0, dp(28), 0)
        }
        screen.addView(sessionStatus, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            topMargin = dp(70)
        })

        // Bottom controls: pause/minimise, mic, close — over the glow.
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val pause = circle("❚❚", 54).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            setOnClickListener {
                sessionScreenDismissed = true
                sessionScreen.visibility = View.GONE
            }
        }
        controls.addView(pause)
        val mic = Button(this).apply {
            text = "🎤"
            textSize = 26f
            setTextColor(WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#7C3AED"),
                    Color.parseColor("#DB2777"),
                    Color.parseColor("#F43F5E")
                )
            ).apply { shape = GradientDrawable.OVAL }
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
                .apply { leftMargin = dp(44); rightMargin = dp(44) }
            setOnClickListener {
                SessionService.instance?.interruptCurrent()
            }
        }
        pressAnimation(mic)
        controls.addView(mic)
        val close = circle("✕", 54).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            setOnClickListener {
                SessionService.stop(this@MainActivity)
                refreshAll()
            }
        }
        controls.addView(close)
        screen.addView(controls, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(54)
        })
        return screen
    }

    private fun refreshStatus(status: String) {
        statusView.text = status
        if (::sessionScreen.isInitialized) {
            // Wake-armed is background listening, not a session:
            // never cover SETUP/Diagnostics with the voice screen.
            val runningNow = SessionService.isRunning &&
                !SessionService.wakeArmed && !sessionScreenDismissed
            if (!SessionService.isRunning) {
                sessionScreenDismissed = false
            }
            if (runningNow && sessionScreen.visibility != View.VISIBLE) {
                sessionScreen.visibility = View.VISIBLE
                sessionScreen.alpha = 0f
                sessionScreen.animate().alpha(1f).setDuration(420)
                    .setInterpolator(
                        android.view.animation.PathInterpolator(
                            0.2f, 0f, 0f, 1f
                        )
                    ).start()
            } else if (!runningNow &&
                sessionScreen.visibility == View.VISIBLE &&
                (SessionService.wakeArmed || sessionScreenDismissed ||
                    !SessionService.isRunning)) {
                sessionScreen.animate().alpha(0f).setDuration(260)
                    .withEndAction {
                        sessionScreen.visibility = View.GONE
                    }.start()
            }
            sessionWave.active = runningNow
            sessionGlow.active = runningNow
            sessionStatus.text = status
        }
        val running = SessionService.isRunning
        if (running) {
            window.addFlags(
                android.view.WindowManager.LayoutParams
                    .FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(
                android.view.WindowManager.LayoutParams
                    .FLAG_KEEP_SCREEN_ON)
        }
        startButton.text = if (running && !SessionService.wakeArmed) {
            "■"
        } else "🎤"
        if (running && sessionStartMs == 0L) {
            sessionStartMs = System.currentTimeMillis()
        }
        if (!running) sessionStartMs = 0L
        if (running && pulseAnimator == null) {
            pulseAnimator = ObjectAnimator.ofFloat(
                startButton, View.SCALE_X, 1f, 1.012f
            ).apply {
                duration = 750
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener {
                    startButton.scaleY = startButton.scaleX
                }
                start()
            }
        } else if (!running) {
            pulseAnimator?.cancel()
            pulseAnimator = null
            startButton.scaleX = 1f
            startButton.scaleY = 1f
        }
    }

    private fun refreshBrainSelection() {
        val current = Prefs.brain(this)
        brains.forEachIndexed { index, (id, _, _) ->
            val (row, dot) = brainRows[index]
            val selected = id == current
            row.background = cardBackground(selected)
            dot.setTextColor(if (selected) AMBER else MUTED)
            // Selection is shown by the saffron hairline + number only.
        }
    }

    private fun refreshBrainFields() {
        val brain = Prefs.brain(this)
        val offline = brain == Prefs.BRAIN_OFFLINE
        keyRow.visibility = if (offline) View.GONE else View.VISIBLE
        if (offline) return
        keyField.hint = when {
            brain == Prefs.BRAIN_CUSTOM -> "Key (local model ke liye khaali chhodo)"
            Prefs.hasApiKey(this, brain) -> "Key saved hai ✓ — badalne ke liye nayi daalo"
            else -> "Apni free API key yahan daalo"
        }
        if (modelField.text.toString() != Prefs.model(this, brain)) {
            modelField.setText(Prefs.model(this, brain))
        }
        val custom = brain == Prefs.BRAIN_CUSTOM
        urlLabel.visibility = if (custom) View.VISIBLE else View.GONE
        urlField.visibility = if (custom) View.VISIBLE else View.GONE
        if (custom && urlField.text.isEmpty()) {
            urlField.setText(Prefs.customBaseUrl(this))
        }
    }

    private fun saveBrainSettings() {
        val brain = Prefs.brain(this)
        if (brain == Prefs.BRAIN_OFFLINE) return
        val key = keyField.text.toString().trim()
        if (key.isNotEmpty()) {
            Prefs.saveApiKey(this, brain, key)
            keyField.text.clear()
        }
        val model = modelField.text.toString().trim()
        if (model.isNotEmpty()) Prefs.setModel(this, brain, model)
        if (brain == Prefs.BRAIN_CUSTOM) {
            val url = urlField.text.toString().trim()
            if (url.isNotEmpty()) Prefs.setCustomBaseUrl(this, url)
        }
        refreshBrainFields()
        toast("Save ho gaya ✓ Ab Start session dabao.")
    }

    private fun openFreeKeyPage() {
        val url = when (Prefs.brain(this)) {
            Prefs.BRAIN_GEMINI -> "https://aistudio.google.com/apikey"
            Prefs.BRAIN_GROQ -> "https://console.groq.com/keys"
            Prefs.BRAIN_OPENROUTER -> "https://openrouter.ai/settings/keys"
            else -> "https://ollama.com/download"
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast("Browser nahi khula: $url")
        }
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                val manager = getSystemService(StatusBarManager::class.java)
                manager.requestAddTileService(
                    ComponentName(this, StartTile::class.java),
                    "Arjuna",
                    android.graphics.drawable.Icon.createWithResource(
                        this, R.drawable.ic_tile
                    ),
                    { it.run() },
                    { result -> runOnUiThread { toast("Tile result: $result") } }
                )
                return
            } catch (e: Exception) {
                // fall through to manual instructions
            }
        }
        toast("Quick Settings kholo → Edit → Arjuna tile add karo.")
    }

    private fun requestWidget() {
        try {
            val manager = AppWidgetManager.getInstance(this)
            if (manager.isRequestPinAppWidgetSupported) {
                manager.requestPinAppWidget(
                    ComponentName(this, StartWidget::class.java), null, null
                )
            } else {
                toast("Home screen long-press → Widgets → Arjuna.")
            }
        } catch (e: Exception) {
            toast("Home screen long-press → Widgets → Arjuna.")
        }
    }

    // ---------- permissions + start ----------

    private fun ensurePermissionsThenStart(command: String? = null) {
        val needed = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) {
            startSession(command)
        } else {
            pendingCommand = command
            requestPermissions(needed.toTypedArray(), REQ_PERMISSIONS)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (micGranted && pendingWakeStart) {
                SessionService.startWakeWord(this)
                toast("ON hai. Bas bolo \"Arjuna\", main jaag jaunga.")
            } else if (micGranted) {
                startSession(pendingCommand)
            } else {
                toast("Microphone permission ke bina session nahi chalega " +
                    "(Android ka rule hai). Permission do, phir Start dabao.")
            }
            pendingCommand = null
            pendingAutostart = false
            pendingWakeStart = false
        }
    }

    private fun startSession(command: String?) {
        // Instant commands work even without Accessibility/cloud key, so
        // only warn when the command actually needs them.
        val isInstant = command != null && FastPath.parse(command) != null
        if (!isInstant && !ArjunaControlsService.isEnabled(this)) {
            toast("Tip: pehle Arjuna Controls on karo, tabhi tap/scroll hoga.")
        }
        val brain = Prefs.brain(this)
        if (!isInstant && brain != Prefs.BRAIN_OFFLINE &&
            brain != Prefs.BRAIN_CUSTOM && !Prefs.hasApiKey(this, brain)) {
            // V23: never block listening for a missing cloud key —
            // direct commands work offline regardless.
            toast("Cloud key nahi hai — direct commands phir bhi " +
                "chalenge.")
        }
        SessionService.start(this, command)
        refreshAll()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
