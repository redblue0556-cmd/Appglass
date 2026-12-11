package com.bubbleapps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight native overlay sparkle burst for floating bubbles, icon taps, and liquid panels
 * in WindowManager views across Android 8 - 16.
 */
object StarOverlayEffect {
    private val COLORS = intArrayOf(
        0xFFFFFFFF.toInt(),
        0xFF7FE7FF.toInt(),
        0xFFFF9EE8.toInt(),
        0xFFFFE588.toInt(),
        0xFF8CFFC9.toInt(),
        0xFFB5A8FF.toInt()
    )

    fun bounce(view: View) {
        view.animate().cancel()
        view.animate()
            .scaleX(1.16f)
            .scaleY(0.86f)
            .setDuration(75L)
            .withEndAction {
                view.animate()
                    .scaleX(0.95f)
                    .scaleY(1.06f)
                    .setDuration(90L)
                    .withEndAction {
                        view.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(120L)
                            .start()
                    }
                    .start()
            }
            .start()
    }

    fun burstAtScreen(ctx: Context, wm: WindowManager, rawX: Float, rawY: Float) {
        val density = ctx.resources.displayMetrics.density
        val boxPx = (160f * density).toInt()
        val view = BurstView(ctx, boxPx / 2f, boxPx / 2f, density)
        val lp = WindowManager.LayoutParams(
            boxPx,
            boxPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            x = (rawX - boxPx / 2f).toInt()
            y = (rawY - boxPx / 2f).toInt()
        }
        val added = runCatching { wm.addView(view, lp); true }.getOrDefault(false)
        if (!added) return
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { wm.removeView(view) }
        }, 560L)
    }

    private data class Particle(
        val angle: Float,
        val speed: Float,
        val size: Float,
        val color: Int,
        val isStar: Boolean,
        val spin: Float
    )

    private class BurstView(
        ctx: Context,
        private val cx: Float,
        private val cy: Float,
        private val density: Float
    ) : View(ctx) {
        private val startMs = SystemClock.uptimeMillis()
        private val durationMs = 520L
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val path = Path()
        private val particles = List(16) { idx ->
            val a = (idx / 16f) * (2f * PI.toFloat()) + Random.nextFloat() * 0.35f
            Particle(
                angle = a,
                speed = (28f + Random.nextFloat() * 44f) * density,
                size = (3.5f + Random.nextFloat() * 4.5f) * density,
                color = COLORS[idx % COLORS.size],
                isStar = idx % 3 != 2,
                spin = (Random.nextFloat() - 0.5f) * 180f
            )
        }

        override fun onDraw(canvas: Canvas) {
            val elapsed = SystemClock.uptimeMillis() - startMs
            val t = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t)
            val alpha = ((1f - t) * 255f).toInt().coerceIn(0, 255)

            // Liquid ripple ring
            ringPaint.color = 0x7FE7FF or (alpha shl 24)
            ringPaint.strokeWidth = (2.2f * (1f - t * 0.6f)) * density
            canvas.drawCircle(cx, cy, (8f + 50f * ease) * density, ringPaint)

            // Stars & dust particles
            for (p in particles) {
                val dist = p.speed * ease
                val px = cx + cos(p.angle) * dist
                val py = cy + sin(p.angle) * dist - (6f * t * t * density)
                val sz = p.size * (1f - t * 0.55f)
                paint.color = (p.color and 0x00FFFFFF) or (alpha shl 24)
                if (p.isStar) {
                    drawStar4(canvas, px, py, sz, p.spin * t)
                } else {
                    canvas.drawCircle(px, py, sz * 0.45f, paint)
                }
            }
            if (t < 1f) {
                postInvalidateOnAnimation()
            }
        }

        private fun drawStar4(canvas: Canvas, x: Float, y: Float, r: Float, rotDeg: Float) {
            val inner = r * 0.34f
            path.reset()
            val rad = Math.toRadians(rotDeg.toDouble())
            for (i in 0 until 8) {
                val radius = if (i % 2 == 0) r else inner
                val a = rad + i * (PI / 4.0)
                val px = x + (cos(a) * radius).toFloat()
                val py = y + (sin(a) * radius).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}
