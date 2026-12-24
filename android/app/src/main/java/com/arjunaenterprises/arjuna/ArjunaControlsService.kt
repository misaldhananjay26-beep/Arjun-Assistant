package com.arjunaenterprises.arjuna

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * "Arjuna Controls" — the hands and eyes. Reads the screen, shows a pointer
 * where Arjuna is working, taps / scrolls / types, takes a screenshot for
 * the cloud brain, and asks the human before sensitive actions.
 * It does nothing until the user starts a session.
 */
class ArjunaControlsService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ArjunaControlsService? = null
            private set

        /** Live voice level 0..1 from the recognizer, drives orb bars. */
        @Volatile var voiceAmplitude: Float = 0f

        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(ctx, ArjunaControlsService::class.java)
                .flattenToString()
            return enabled.split(':').any {
                it.equals(me, ignoreCase = true) ||
                    it.contains(ctx.packageName, ignoreCase = true)
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var pointerView: View? = null
    private var pointerParams: WindowManager.LayoutParams? = null
    private var miniOrb: MiniOrbView? = null
    private var miniOrbParams: WindowManager.LayoutParams? = null
    private var miniPanel: LinearLayout? = null
    private var miniPanelText: TextView? = null
    private var miniPanelState: TextView? = null
    private var miniStatus: String = ""
    private var miniState: String = "IDLE"
    private var confirmView: LinearLayout? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Arjuna reads the screen on demand during a session; it does not
        // watch or record anything in the background.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        hideAllOverlays()
        if (instance === this) instance = null
        super.onDestroy()
    }

    // ---------- screen reading ----------

    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private data class ScreenItem(
        val label: String, val cx: Int, val cy: Int, val clickable: Boolean
    )

    private fun collectItems(): List<ScreenItem> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<ScreenItem>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400 && out.size < 60) {
            val node = queue.removeFirst()
            visited++
            try {
                if (node.isVisibleToUser && !node.isPassword) {
                    val label = (node.text?.toString()?.trim()
                        ?: node.contentDescription?.toString()?.trim() ?: "")
                    if (label.isNotEmpty()) {
                        val r = Rect()
                        node.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0) {
                            out.add(
                                ScreenItem(
                                    label.take(80),
                                    (r.centerX() * 1000 / screenW()).coerceIn(0, 1000),
                                    (r.centerY() * 1000 / screenH()).coerceIn(0, 1000),
                                    node.isClickable
                                )
                            )
                        }
                    }
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            } catch (e: Exception) {
                // Node went stale mid-traversal; keep going with the rest.
            }
        }
        return out.distinctBy { it.label to it.cx to it.cy }
    }

    fun screenItemCount(): Int = collectItems().size

    fun screenTextsForBrain(): String =
        collectItems().joinToString("\n") {
            "\"${it.label}\" @ ${it.cx},${it.cy}" + if (it.clickable) " [tap]" else ""
        }

    fun readScreenAloud(): String {
        val items = collectItems().map { it.label }.distinct()
        if (items.isEmpty()) return "Screen par kuch padhne ko nahi mila."
        return "Screen par hai: " + items.take(14).joinToString(", ") + "."
    }

    fun currentAppPackage(): String =
        rootInActiveWindow?.packageName?.toString() ?: ""

    // ---------- finding + tapping by label ----------

    private fun findBoundsByText(target: String): Rect? {
        val root = rootInActiveWindow ?: return null
        val wanted = target.trim().lowercase()
        var best: Rect? = null
        var bestScore = -1
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 500) {
            val node = queue.removeFirst()
            visited++
            try {
                if (node.isVisibleToUser) {
                    val label = (node.text?.toString()
                        ?: node.contentDescription?.toString() ?: "")
                        .trim().lowercase()
                    if (label.isNotEmpty()) {
                        val score = when {
                            label == wanted -> 5
                            label.startsWith(wanted) -> 4
                            label.contains(wanted) || wanted.contains(label) -> 3
                            tokenOverlap(label, wanted) -> 2
                            editDistance(label, wanted) <= 2 &&
                                wanted.length >= 5 -> 1
                            else -> -1
                        }
                        if (score > bestScore) {
                            val r = Rect()
                            node.getBoundsInScreen(r)
                            if (r.width() > 0 && r.height() > 0) {
                                best = r
                                bestScore = score
                                if (score == 5 && node.isClickable) return r
                            }
                        }
                    }
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            } catch (e: Exception) {
                // stale node; continue
            }
        }
        return best
    }

    private fun tokenOverlap(a: String, b: String): Boolean {
        val at = a.split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        val bt = b.split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (at.isEmpty() || bt.isEmpty()) return false
        return at.intersect(bt).size * 2 >= minOf(at.size, bt.size)
    }

    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 3) return 99
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(
                    prev[j] + 1, cur[j - 1] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                )
            }
            prev = cur
        }
        return prev[b.length]
    }

    fun tapNth(n: Int): Boolean {
        val items = collectItems().filter { it.clickable }
        val item = items.getOrNull(n - 1) ?: return false
        return tapNormalized(item.cx, item.cy)
    }

    fun tapText(target: String): Boolean {
        val bounds = findBoundsByText(target) ?: return false
        showPointer(bounds.centerX(), bounds.centerY(), target)
        return tapPixel(bounds.centerX(), bounds.centerY())
    }

    /**
     * Tap by label, scrolling to search when it is off-screen — the way
     * a human looks for a button instead of giving up immediately.
     * Blocking; call from a worker thread.
     */
    fun tapTextSearching(target: String): Boolean {
        if (tapText(target)) return true
        repeat(3) {
            scrollDown()
            Thread.sleep(450)
            if (tapText(target)) return true
        }
        repeat(3) { scrollUp(); Thread.sleep(350) }
        return tapText(target)
    }

    fun pointText(target: String): Boolean {
        val bounds = findBoundsByText(target) ?: return false
        showPointer(bounds.centerX(), bounds.centerY(), target)
        return true
    }

    // ---------- gestures ----------

    fun tapNormalized(x1000: Int, y1000: Int): Boolean {
        val x = (x1000.coerceIn(0, 1000) * screenW() / 1000)
        val y = (y1000.coerceIn(0, 1000) * screenH() / 1000)
        showPointer(x, y, null)
        return tapPixel(x, y)
    }

    private fun tapPixel(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipeNormalized(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val path = Path().apply {
            moveTo(x1.coerceIn(0, 1000) * screenW() / 1000f,
                y1.coerceIn(0, 1000) * screenH() / 1000f)
            lineTo(x2.coerceIn(0, 1000) * screenW() / 1000f,
                y2.coerceIn(0, 1000) * screenH() / 1000f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun scrollDown(): Boolean = swipeNormalized(500, 750, 500, 300)
    fun scrollUp2(): Boolean = scrollUp()
    fun scrollLeft(): Boolean = swipeNormalized(750, 500, 250, 500)
    fun scrollRight(): Boolean = swipeNormalized(250, 500, 750, 500)

    fun longPressNormalized(x1000: Int, y1000: Int): Boolean {
        val x = x1000.coerceIn(0, 1000) * screenW() / 1000f
        val y = y1000.coerceIn(0, 1000) * screenH() / 1000f
        showPointer(x.toInt(), y.toInt(), "long press")
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 650))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun longPressText(target: String): Boolean {
        val bounds = findBoundsByText(target) ?: return false
        val x = bounds.centerX() * 1000 / screenW()
        val y = bounds.centerY() * 1000 / screenH()
        return longPressNormalized(x, y)
    }

    fun doubleTapText(target: String): Boolean {
        if (!tapText(target)) return false
        Thread.sleep(160)
        return tapText(target)
    }

    /** Edit actions on the focused text field: copy/paste/cut/select-all. */
    fun editAction(kind: String): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return false
        if (focused.isPassword) return false
        val actionId = when (kind) {
            "copy" -> AccessibilityNodeInfo.ACTION_COPY
            "paste" -> AccessibilityNodeInfo.ACTION_PASTE
            "cut" -> AccessibilityNodeInfo.ACTION_CUT
            "select_all" -> {
                val text = focused.text?.toString() ?: return false
                val args = Bundle().apply {
                    putInt(
                        AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_START_INT, 0
                    )
                    putInt(
                        AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_END_INT, text.length
                    )
                }
                return focused.performAction(
                    AccessibilityNodeInfo.ACTION_SET_SELECTION, args
                )
            }
            else -> return false
        }
        return focused.performAction(actionId)
    }

    /** Delete last word (or clear all) in the focused field. */
    fun deleteText(all: Boolean): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return false
        if (focused.isPassword || !focused.isEditable) return false
        val existing = focused.text?.toString() ?: return false
        val next = if (all) "" else {
            existing.trimEnd().substringBeforeLast(" ", "")
        }
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo
                    .ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next
            )
        }
        return focused.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT, args
        )
    }

    fun scrollUp(): Boolean = swipeNormalized(500, 300, 500, 750)

    fun typeText(text: String): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            val existing = focused.text?.toString() ?: ""
            val hint = if (Build.VERSION.SDK_INT >= 26) {
                focused.hintText?.toString() ?: ""
            } else ""
            val newText = when {
                existing.isBlank() || existing == hint -> text
                existing.endsWith(" ") -> existing + text
                else -> existing + " " + text
            }
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    newText
                )
            }
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        // No focused field: try the first editable field on screen.
        val root = rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 300) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable && node.isVisibleToUser && !node.isPassword) {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        text
                    )
                }
                return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    /** Presses the keyboard's Enter/Search key in the focused field. */
    fun pressEnter(): Boolean {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(
            AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
        )
    }

    fun global(action: String): Boolean = when (action) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        "quicksettings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        "lock" -> if (android.os.Build.VERSION.SDK_INT >= 28) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else false
        "screenshot" -> if (android.os.Build.VERSION.SDK_INT >= 28) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else false
        else -> false
    }

    // ---------- opening apps ----------

    fun openApp(name: String): String? {
        val wanted = name.trim().lowercase()
        val known = mapOf(
            "gmail" to "com.google.android.gm",
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "instagram" to "com.instagram.android",
            "telegram" to "org.telegram.messenger",
            "play store" to "com.android.vending",
            "photos" to "com.google.android.apps.photos",
            "drive" to "com.google.android.apps.docs",
            "calendar" to "com.google.android.calendar",
            "messages" to "com.google.android.apps.messaging",
            "phone" to "com.google.android.dialer",
            "camera" to "com.android.camera2",
            "gpay" to "com.google.android.apps.nbu.paisa.user",
            "google pay" to "com.google.android.apps.nbu.paisa.user",
            "phonepe" to "com.phonepe.app",
            "paytm" to "net.one97.paytm",
            "bhim" to "in.org.npci.upiapp",
            "gallery" to "com.google.android.apps.photos",
            "files" to "com.google.android.apps.nbu.files",
            "file manager" to "com.google.android.apps.nbu.files",
            "clock" to "com.google.android.deskclock",
            "alarm" to "com.google.android.deskclock",
            "notes" to "com.google.android.keep",
            "keep" to "com.google.android.keep",
            "calculator" to "com.google.android.calculator",
            "spotify" to "com.spotify.music",
            "twitter" to "com.twitter.android",
            "x" to "com.twitter.android",
            "linkedin" to "com.linkedin.android",
            "facebook" to "com.facebook.katana",
            "snapchat" to "com.snapchat.android",
            "zoom" to "us.zoom.videomeetings",
            "meet" to "com.google.android.apps.meetings",
            "gmail app" to "com.google.android.gm",
            "mail" to "com.google.android.gm",
            "browser" to "com.android.chrome"
        )
        known[wanted]?.let { pkg ->
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(intent)
                    return name.replaceFirstChar { it.uppercase() }
                } catch (e: Exception) { /* fall through to search */ }
            }
        }
        if (wanted in listOf("settings", "setting")) {
            startActivity(
                Intent(Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "Settings"
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
        var bestLabel: String? = null
        var bestPkg: String? = null
        var bestScore = -1
        for (info in apps) {
            val label = info.loadLabel(packageManager).toString()
            val l = label.lowercase()
            val score = when {
                l == wanted -> 5
                l.startsWith(wanted) -> 4
                l.contains(wanted) -> 3
                wanted.contains(l) && l.length > 2 -> 2
                editDistance(l, wanted) <= 2 && wanted.length >= 5 -> 1
                else -> -1
            }
            if (score > bestScore) {
                bestScore = score
                bestLabel = label
                bestPkg = info.activityInfo.packageName
            }
        }
        val pkg = bestPkg ?: return null
        if (bestScore < 1) return null
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return bestLabel
    }

    // ---------- screenshot for the cloud brain ----------

    /** Blocking screenshot (call from a worker thread). Null if blocked. */
    fun screenshotJpegBase64(): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        var result: String? = null
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                Executors.newSingleThreadExecutor(),
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        try {
                            val buffer = screenshot.hardwareBuffer
                            val bmp = Bitmap.wrapHardwareBuffer(
                                buffer, screenshot.colorSpace
                            )
                            if (bmp != null) {
                                val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                                val scaled = if (soft.width > 448) {
                                    val h = soft.height * 448 / soft.width
                                    Bitmap.createScaledBitmap(soft, 448, h, true)
                                } else soft
                                val out = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, 45, out)
                                result = Base64.encodeToString(
                                    out.toByteArray(), Base64.NO_WRAP
                                )
                            }
                            buffer.close()
                        } catch (e: Exception) {
                            result = null
                        }
                        latch.countDown()
                    }

                    override fun onFailure(errorCode: Int) {
                        result = null
                        latch.countDown()
                    }
                }
            )
        } catch (e: Exception) {
            return null
        }
        latch.await(4, TimeUnit.SECONDS)
        return result
    }

    // ---------- overlays: pointer, bubble, confirm ----------

    private fun overlayParams(w: Int, h: Int, touchable: Boolean):
            WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            w, h,
            if (android.provider.Settings.canDrawOverlays(this)) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            },
            flags,
            PixelFormat.TRANSLUCENT
        )
    }

    private var pointerX = -1
    private var pointerY = -1
    private var rippleView: View? = null

    fun showPointer(x: Int, y: Int, label: String?) {
        main.post {
            try {
                val wm = windowManager ?: return@post
                val size = (46 * resources.displayMetrics.density).toInt()
                if (pointerView == null) {
                    val v = TextView(this).apply {
                        text = "➤"
                        textSize = 17f
                        setTextColor(Color.parseColor("#EBE8E2"))
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.parseColor("#141414"))
                            setStroke(3, Color.parseColor("#A855F7"))
                        }
                        elevation = 8f
                    }
                    val params = overlayParams(size, size, touchable = false).apply {
                        gravity = Gravity.TOP or Gravity.START
                    }
                    pointerView = v
                    pointerParams = params
                    wm.addView(v, params)
                    pointerX = x; pointerY = y
                }
                val view = pointerView ?: return@post
                val params = pointerParams ?: return@post
                // Glide from the old spot to the new one (160 ms) so the
                // eye can follow where Arjuna is about to tap.
                val startX = if (pointerX < 0) x else pointerX
                val startY = if (pointerY < 0) y else pointerY
                pointerX = x; pointerY = y
                val animator = android.animation.ValueAnimator.ofFloat(0f, 1f)
                animator.duration = 160
                animator.interpolator =
                    android.view.animation.DecelerateInterpolator()
                animator.addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    params.x = ((startX + (x - startX) * t) - size / 2)
                        .toInt().coerceAtLeast(0)
                    params.y = ((startY + (y - startY) * t) - size / 2)
                        .toInt().coerceAtLeast(0)
                    try { wm.updateViewLayout(view, params) }
                    catch (e: Exception) { /* view gone */ }
                }
                animator.start()
                // Tap bounce + expanding ripple ring.
                view.animate().scaleX(1.3f).scaleY(1.3f).setDuration(90)
                    .withEndAction {
                        view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(140).start()
                    }.start()
                showRipple(x, y)
                if (!label.isNullOrBlank()) showBubble("🏹 $label")
            } catch (e: Exception) {
                // Overlay is a nicety; never break the action for it.
            }
        }
    }

    private fun showRipple(x: Int, y: Int) {
        try {
            val wm = windowManager ?: return
            rippleView?.let { try { wm.removeView(it) } catch (e: Exception) {} }
            val density = resources.displayMetrics.density
            val size = (72 * density).toInt()
            val ring = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke((3 * density).toInt(),
                        Color.parseColor("#A855F7"))
                }
            }
            val params = overlayParams(size, size, touchable = false).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = (x - size / 2).coerceAtLeast(0)
                this.y = (y - size / 2).coerceAtLeast(0)
            }
            rippleView = ring
            wm.addView(ring, params)
            ring.scaleX = 0.35f; ring.scaleY = 0.35f; ring.alpha = 0.95f
            ring.animate().scaleX(1.25f).scaleY(1.25f).alpha(0f)
                .setDuration(380)
                .withEndAction {
                    try { wm.removeView(ring) } catch (e: Exception) {}
                    if (rippleView === ring) rippleView = null
                }.start()
        } catch (e: Exception) {
            // ignore
        }
    }

    /**
     * Minimized mode: a small draggable orb that floats over other apps
     * during a session (the pattern shipping assistants use). State is
     * shown by motion — listening: bars move; working: arc sweeps.
     * Tap expands a panel (status + Stop + Open app), drag moves it and
     * it snaps to the nearest edge, long-press stops the session.
     */
    class MiniOrbView(context: Context) : GlassOrbView(context) {
        var state: String = "IDLE"
            set(value) {
                field = value
                active = value != "IDLE"
            }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private var ringAngle = 0f
        private val ringAnimator = android.animation.ValueAnimator
            .ofFloat(0f, 360f).apply {
                duration = 1600
                repeatCount = android.animation.ValueAnimator.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    ringAngle = it.animatedValue as Float
                    invalidate()
                }
            }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (!ringAnimator.isStarted) ringAnimator.start()
        }

        override fun onDetachedFromWindow() {
            ringAnimator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) / 2f
            when (state) {
                "WORKING" -> {
                    ringPaint.color = Color.parseColor("#E879F9")
                    ringPaint.strokeWidth = r * 0.07f
                    val rr = r * 0.97f
                    canvas.drawArc(
                        RectF(cx - rr, cy - rr, cx + rr, cy + rr),
                        ringAngle, 120f, false, ringPaint
                    )
                }
                "LISTENING" -> {
                    // Voice bars at the bottom of the orb.
                    ringPaint.strokeWidth = r * 0.09f
                    for (i in -2..2) {
                        val phase = Math.toRadians(
                            (ringAngle * 2 + i * 55).toDouble()
                        )
                        val amp = 0.35f + voiceAmplitude * 0.85f
                        val h = r * (0.10f + 0.26f * amp *
                            (kotlin.math.sin(phase) * 0.5 + 0.5).toFloat())
                        ringPaint.color = if (i == 0) {
                            Color.parseColor("#E879F9")
                        } else Color.WHITE
                        val x = cx + i * r * 0.26f
                        val yBase = cy + r * 0.72f
                        canvas.drawLine(x, yBase - h, x, yBase + h, ringPaint)
                    }
                }
            }
        }
    }

    private fun cleanStatus(status: String): String = status
        .replace("🏹", "").replace("🎙️", "").trim()

    fun showBubble(status: String) {
        val clean = cleanStatus(status)
        miniStatus = clean
        miniState = when {
            status.contains("🎙") || clean.contains("Sun raha") ||
                clean.contains("sun raha") -> "LISTENING"
            clean.contains("band") -> "IDLE"
            else -> "WORKING"
        }
        main.post {
            try {
                val wm = windowManager ?: return@post
                if (!Prefs.floatingOrb(this)) {
                    miniPanelText?.text = clean
                    return@post
                }
                if (miniOrb == null) createMiniOrb(wm)
                miniOrb?.state = miniState
                miniOrb?.invalidate()
                miniPanelText?.text = clean
                miniPanelState?.text = "ARJUNA — $miniState"
            } catch (e: Exception) {
                // Overlay is a nicety; never break the action for it.
            }
        }
    }

    private fun createMiniOrb(wm: WindowManager) {
        val density = resources.displayMetrics.density
        val size = (76 * density).toInt()
        val orb = MiniOrbView(this).apply {
            elevation = 10f
            contentDescription = "Arjuna mini orb. Tap to expand, " +
                "drag to move, long-press to stop."
        }
        val params = overlayParams(size, size, touchable = true).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW() - size - (14 * density).toInt()
            y = (screenH() * 0.42f).toInt()
        }
        miniOrb = orb
        miniOrbParams = params
        wm.addView(orb, params)
        // Entrance: scale + fade, mechanical and quick.
        orb.alpha = 0f
        orb.scaleX = 0.6f; orb.scaleY = 0.6f
        orb.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(240)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()

        var downX = 0f; var downY = 0f
        var startX = 0; var startY = 0
        var moved = false
        var downTime = 0L
        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    moved = false
                    downTime = System.currentTimeMillis()
                    orb.animate().scaleX(0.92f).scaleY(0.92f)
                        .setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) >
                        14 * density) moved = true
                    if (moved) {
                        params.x = (startX + dx).toInt()
                            .coerceIn(0, screenW() - size)
                        params.y = (startY + dy).toInt()
                            .coerceIn(0, screenH() - size)
                        try { wm.updateViewLayout(orb, params) }
                        catch (e: Exception) { /* gone */ }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    orb.animate().scaleX(1f).scaleY(1f)
                        .setDuration(160)
                        .setInterpolator(
                            android.view.animation.DecelerateInterpolator())
                        .start()
                    val held = System.currentTimeMillis() - downTime
                    when {
                        !moved && held > 550 ->
                            SessionService.stop(this@ArjunaControlsService)
                        !moved -> toggleMiniPanel()
                        else -> snapMiniOrbToEdge(wm, orb, params, size)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapMiniOrbToEdge(
        wm: WindowManager, orb: View,
        params: WindowManager.LayoutParams, size: Int
    ) {
        val density = resources.displayMetrics.density
        val margin = (12 * density).toInt()
        val targetX = if (params.x + size / 2 < screenW() / 2) {
            margin
        } else {
            screenW() - size - margin
        }
        val fromX = params.x
        val animator = android.animation.ValueAnimator
            .ofFloat(0f, 1f).apply {
                duration = 260
                interpolator =
                    android.view.animation.DecelerateInterpolator()
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    params.x = (fromX + (targetX - fromX) * t).toInt()
                    try { wm.updateViewLayout(orb, params) }
                    catch (e: Exception) { /* gone */ }
                }
            }
        animator.start()
    }

    private fun toggleMiniPanel() {
        if (miniPanel != null) hideMiniPanel() else showMiniPanel()
    }

    private fun showMiniPanel() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val paper = Color.parseColor("#EBE8E2")
        val muted = Color.parseColor("#8A877F")
        val saffron = Color.parseColor("#A855F7")
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (18 * density).toInt(), (16 * density).toInt(),
                (18 * density).toInt(), (16 * density).toInt()
            )
            background = GradientDrawable().apply {
                // Bottom-sheet shape: rounded top, square bottom.
                cornerRadii = floatArrayOf(
                    22 * density, 22 * density, 22 * density, 22 * density,
                    0f, 0f, 0f, 0f
                )
                setColor(Color.parseColor("#141412"))
                setStroke(1, Color.parseColor("#262626"))
            }
            elevation = 18f
        }
        // Sheet handle bar
        card.addView(View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = 3 * density
                setColor(Color.parseColor("#3A3A36"))
            }
            layoutParams = LinearLayout.LayoutParams(
                (44 * density).toInt(), (5 * density).toInt()
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * density).toInt()
            }
        })
        card.addView(GlassOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                (168 * density).toInt(), (168 * density).toInt()
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (6 * density).toInt()
            }
        })
        miniPanelState = TextView(this).apply {
            text = "ARJUNA — $miniState"
            setTextColor(muted)
            textSize = 11f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.14f
        }
        miniPanelText = TextView(this).apply {
            text = miniStatus
            setTextColor(paper)
            textSize = 16f
            setPadding(0, (8 * density).toInt(), 0, (14 * density).toInt())
        }
        card.addView(miniPanelState)
        card.addView(miniPanelText)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun panelButton(
            label: String, filled: Boolean, action: () -> Unit
        ) = Button(this).apply {
            text = label
            textSize = 14f
            setTextColor(if (filled) Color.BLACK else paper)
            background = GradientDrawable().apply {
                cornerRadius = 8 * density
                if (filled) setColor(saffron) else {
                    setColor(Color.TRANSPARENT)
                    setStroke(1, Color.parseColor("#262626"))
                }
            }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { rightMargin = (8 * density).toInt() }
        }
        row.addView(panelButton("Bolo", filled = true) {
            hideMiniPanel()
            SessionService.interrupt()
        })
        row.addView(panelButton("Stop", filled = false) {
            SessionService.stop(this@ArjunaControlsService)
        })
        row.addView(panelButton("Open app", filled = false) {
            hideMiniPanel()
            try {
                startActivity(
                    Intent(this@ArjunaControlsService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) { /* ignore */ }
        })
        // Minimize = tap the orb again; panel stays three actions.
        card.addView(row)
        val params = overlayParams(
            screenW(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            touchable = true
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 0
        }
        miniPanel = card
        wm.addView(card, params)
        card.alpha = 0f
        card.translationY = 140 * density
        card.animate().alpha(1f).translationY(0f)
            .setDuration(420)
            .setInterpolator(
                android.view.animation.OvershootInterpolator(0.55f)
            )
            .start()
    }

    fun hideBubble() {
        main.post {
            try {
                miniOrb?.let { windowManager?.removeView(it) }
            } catch (e: Exception) { /* already gone */ }
            miniOrb = null
            hideMiniPanel()
        }
    }

    private fun hideMiniPanel() {
        val panel = miniPanel ?: return
        miniPanel = null
        miniPanelText = null
        miniPanelState = null
        panel.animate().alpha(0f).translationY(24f).setDuration(180)
            .withEndAction {
                try { windowManager?.removeView(panel) }
                catch (e: Exception) { /* gone */ }
            }.start()
    }

    /** Ask the human before a sensitive action. Blocks the agent thread. */
    fun awaitConfirm(message: String): Boolean {
        val latch = CountDownLatch(1)
        var allowed = false
        main.post {
            try {
                val wm = windowManager ?: run { latch.countDown(); return@post }
                hideConfirm()
                val density = resources.displayMetrics.density
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        (18 * density).toInt(), (16 * density).toInt(),
                        (18 * density).toInt(), (16 * density).toInt()
                    )
                    background = GradientDrawable().apply {
                        cornerRadius = 12 * density
                        setColor(Color.parseColor("#141414"))
                        setStroke(1, Color.parseColor("#262626"))
                    }
                    elevation = 16f
                }
                card.addView(TextView(this).apply {
                    text = "🏹 Arjuna permission maang raha hai"
                    setTextColor(Color.parseColor("#A855F7"))
                    textSize = 16f
                })
                card.addView(TextView(this).apply {
                    text = message
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    setPadding(0, (8 * density).toInt(), 0, (12 * density).toInt())
                })
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                val deny = Button(this).apply {
                    text = "Nahi"
                    setOnClickListener {
                        allowed = false; hideConfirm(); latch.countDown()
                    }
                }
                val allow = Button(this).apply {
                    text = "Haan, karo"
                    setOnClickListener {
                        allowed = true; hideConfirm(); latch.countDown()
                    }
                }
                row.addView(deny, LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(allow, LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                card.addView(row)
                val params = overlayParams(
                    (screenW() * 0.88).toInt(),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    touchable = true
                ).apply { gravity = Gravity.CENTER }
                confirmView = card
                wm.addView(card, params)
                card.alpha = 0f
                card.scaleX = 0.92f; card.scaleY = 0.92f
                card.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(220)
                    .setInterpolator(
                        android.view.animation.DecelerateInterpolator())
                    .start()
            } catch (e: Exception) {
                latch.countDown()
            }
        }
        // No answer in 25 seconds = No. Safety first.
        latch.await(25, TimeUnit.SECONDS)
        main.post { hideConfirm() }
        return allowed
    }

    private fun hideConfirm() {
        try {
            confirmView?.let { windowManager?.removeView(it) }
        } catch (e: Exception) { /* already gone */ }
        confirmView = null
    }

    fun hideAllOverlays() {
        main.post {
            try { pointerView?.let { windowManager?.removeView(it) } }
            catch (e: Exception) { /* ignore */ }
            try { miniOrb?.let { windowManager?.removeView(it) } }
            catch (e: Exception) { /* ignore */ }
            try { miniPanel?.let { windowManager?.removeView(it) } }
            catch (e: Exception) { /* ignore */ }
            try { rippleView?.let { windowManager?.removeView(it) } }
            catch (e: Exception) { /* ignore */ }
            rippleView = null
            pointerX = -1; pointerY = -1
            hideConfirm()
            pointerView = null
            miniOrb = null
            miniOrbParams = null
            miniPanel = null
            miniPanelText = null
            miniPanelState = null
        }
    }
}
