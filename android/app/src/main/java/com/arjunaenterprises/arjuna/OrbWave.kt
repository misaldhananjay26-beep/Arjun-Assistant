package com.arjunaenterprises.arjuna

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fluid iridescent orb — layered morphing blobs with a violet /
 * magenta / amber sweep, breathing with the voice level. Hero of the
 * home screen, in the language of modern AI assistant apps.
 */
class FluidOrbView(context: Context) : View(context) {
    var active: Boolean = false
    private var time = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 9000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            time = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    private fun blobPath(
        cx: Float, cy: Float, baseR: Float, phase: Float, wobble: Float
    ): Path {
        val path = Path()
        val points = 72
        for (i in 0..points) {
            val a = (i.toFloat() / points) * Math.PI * 2
            val r = baseR * (1f +
                wobble * sin(a * 3 + phase).toFloat() +
                wobble * 0.6f * sin(a * 5 - phase * 1.4f).toFloat())
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val amp = if (active) {
            0.92f + ArjunaControlsService.voiceAmplitude * 0.22f
        } else 0.92f
        val baseR = minOf(width, height) / 2f * 0.78f * amp
        val phase = Math.toRadians(time.toDouble()).toFloat()

        fill.shader = RadialGradient(
            cx, cy, baseR * 1.55f,
            intArrayOf(
                Color.argb(90, 168, 85, 247),
                Color.argb(36, 236, 72, 153),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, baseR * 1.55f, fill)

        val sweep = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.parseColor("#7C3AED"),
                Color.parseColor("#DB2777"),
                Color.parseColor("#F59E0B"),
                Color.parseColor("#2563EB"),
                Color.parseColor("#9333EA"),
                Color.parseColor("#7C3AED")
            ),
            null
        )
        val matrix = Matrix()
        matrix.postRotate(time, cx, cy)
        sweep.setLocalMatrix(matrix)
        fill.shader = sweep
        canvas.drawPath(blobPath(cx, cy, baseR, phase, 0.055f), fill)

        val inner = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.argb(150, 30, 10, 60),
                Color.argb(40, 120, 40, 180),
                Color.argb(150, 80, 10, 50),
                Color.argb(150, 30, 10, 60)
            ),
            null
        )
        val m2 = Matrix()
        m2.postRotate(-time * 0.7f, cx, cy)
        inner.setLocalMatrix(m2)
        fill.shader = inner
        canvas.drawPath(
            blobPath(cx, cy, baseR * 0.82f, -phase * 1.2f, 0.08f), fill
        )

        fill.shader = RadialGradient(
            cx - baseR * 0.38f, cy - baseR * 0.44f, baseR * 0.55f,
            intArrayOf(Color.argb(150, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(blobPath(cx, cy, baseR, phase, 0.055f), fill)
        fill.shader = null
    }
}

/** Layered waveform mesh, violet lines breathing with the voice. */
class WaveMeshView(context: Context) : View(context) {
    var active: Boolean = false
    private var time = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
    }
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 5200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            time = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cy = height / 2f
        val amp = if (active) {
            0.45f + ArjunaControlsService.voiceAmplitude * 1.1f
        } else 0.22f
        val layers = 9
        for (layer in 0 until layers) {
            val t = layer.toFloat() / (layers - 1)
            line.color = Color.argb(
                (40 + 150 * (1f - kotlin.math.abs(t - 0.5f) * 2)).toInt(),
                192, 132, 252
            )
            val path = Path()
            val steps = 90
            for (i in 0..steps) {
                val x = width * i.toFloat() / steps
                val env = sin(Math.PI * i / steps).toFloat()
                val y = cy + env * height * 0.42f * amp *
                    sin(
                        i * 0.16f +
                            Math.toRadians(time.toDouble()).toFloat() * 2 +
                            layer * 0.55f
                    ).toFloat() *
                    (0.35f + 0.65f * sin(Math.PI * t).toFloat())
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, line)
        }
    }
}

/**
 * Jarvis-style bottom glow for the voice screen: a violet-to-red
 * radial bloom rising from the bottom edge with expanding rings
 * around the mic, breathing with the voice level.
 */
class GlowView(context: Context) : View(context) {
    var active: Boolean = false
    private var time = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            time = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val micY = height * 0.80f
        val amp = if (active) {
            0.75f + ArjunaControlsService.voiceAmplitude * 0.7f
        } else 0.55f
        val pulse = 1f + 0.08f * sin(
            Math.toRadians(time.toDouble() * 2).toFloat()
        ).toFloat()

        // Bottom bloom: violet core into magenta/red, fading to black.
        fill.shader = RadialGradient(
            cx, height * 1.02f, width * 0.95f * amp * pulse,
            intArrayOf(
                Color.argb(235, 220, 38, 38),
                Color.argb(210, 190, 24, 93),
                Color.argb(160, 124, 58, 237),
                Color.argb(60, 76, 29, 149),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.28f, 0.55f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.shader = null

        // Expanding Jarvis rings around the mic.
        for (i in 0 until 3) {
            val phase = ((time / 360f) + i / 3f) % 1f
            val radius = (46f + phase * 120f) * amp *
                resources.displayMetrics.density
            ring.color = Color.argb(
                (110 * (1f - phase)).toInt(), 255, 200, 220
            )
            ring.strokeWidth = 1.6f * resources.displayMetrics.density
            canvas.drawCircle(cx, micY, radius, ring)
        }
    }
}

/**
 * The iridescent glass orb Misal chose, alive: slow rotation sway,
 * breathing scale, voice-amplitude swell, moving specular shine and
 * a soft coloured glow. Used on home, voice screen, panel and the
 * floating mini orb while listening / following commands.
 */
open class GlassOrbView(context: Context) : View(context) {
    var active: Boolean = true
    private var time = 0f
    private val bitmap: android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(
            resources, R.drawable.glass_orb
        )
    } catch (e: Exception) {
        null
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or
        Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 7000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            time = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseR = minOf(width, height) / 2f
        val phase = Math.toRadians(time.toDouble()).toFloat()
        val breathe = 1f + 0.035f * sin(phase * 2).toFloat()
        val swell = if (active) {
            1f + ArjunaControlsService.voiceAmplitude * 0.13f
        } else 1f
        val r = baseR * 0.92f * breathe * swell

        // Coloured glow behind the glass
        glow.shader = RadialGradient(
            cx, cy, r * 1.45f,
            intArrayOf(
                Color.argb(95, 59, 130, 246),
                Color.argb(55, 219, 39, 119),
                Color.argb(28, 245, 158, 11),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.45f, glow)
        glow.shader = null

        val bmp = bitmap ?: return
        canvas.save()
        // Gentle rotation sway + float, like a living glass bubble
        val sway = 14f * sin(phase).toFloat()
        val floatY = baseR * 0.035f * sin(phase * 2 + 1.2f).toFloat()
        canvas.translate(cx, cy + floatY)
        canvas.rotate(sway)
        val clip = Path().apply {
            addCircle(0f, 0f, r, Path.Direction.CW)
        }
        canvas.clipPath(clip)
        val dst = android.graphics.RectF(-r, -r, r, r)
        canvas.drawBitmap(bmp, null, dst, paint)
        // Moving specular shine across the glass
        val shineX = -r + (time / 360f) * r * 2.6f
        glow.shader = RadialGradient(
            shineX, -r * 0.45f, r * 0.75f,
            intArrayOf(
                Color.argb(70, 255, 255, 255), Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, r, glow)
        glow.shader = null
        canvas.restore()

        // Thin iridescent rim
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = baseR * 0.022f
            shader = SweepGradient(
                cx, cy + floatY,
                intArrayOf(
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#E879F9"),
                    Color.parseColor("#F59E0B"),
                    Color.parseColor("#2DD4BF"),
                    Color.parseColor("#38BDF8")
                ),
                null
            )
        }
        val m = Matrix()
        m.postRotate(time, cx, cy + floatY)
        (rim.shader as SweepGradient).setLocalMatrix(m)
        canvas.drawCircle(cx, cy + floatY, r, rim)
    }
}
