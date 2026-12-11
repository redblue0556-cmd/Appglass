package com.bubbleapps

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.WindowManager

object Glass {
    fun dp(ctx: Context, value: Float): Int =
        (value * ctx.resources.displayMetrics.density).toInt()

    fun dpF(ctx: Context, value: Float): Float =
        value * ctx.resources.displayMetrics.density

    fun screenSize(ctx: Context, wm: WindowManager): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val pt = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(pt)
            pt
        }
    }

    fun applyWindowBlur(lp: WindowManager.LayoutParams, radiusPx: Int) {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                lp.blurBehindRadius = radiusPx
            }
        }
    }

    fun card(
        ctx: Context,
        radiusDp: Float = 22f,
        fillColor: Int = 0x52101A36,
        strokeColor: Int = 0x77FFFFFF
    ): Drawable = LiquidPanelDrawable(
        radiusPx = dpF(ctx, radiusDp),
        topTint = fillColor,
        bottomTint = adjustAlpha(fillColor, 0.78f),
        borderPx = dpF(ctx, 1.4f).coerceAtLeast(2f),
        chromatic = true,
        accentColor = strokeColor
    )

    fun pill(
        ctx: Context,
        fillColor: Int = 0x42FFFFFF,
        strokeColor: Int = 0x88FFFFFF.toInt()
    ): Drawable = LiquidPanelDrawable(
        radiusPx = dpF(ctx, 999f),
        topTint = fillColor,
        bottomTint = adjustAlpha(fillColor, 0.72f),
        borderPx = dpF(ctx, 1.3f).coerceAtLeast(2f),
        chromatic = true,
        accentColor = strokeColor
    )

    private fun adjustAlpha(color: Int, factor: Float): Int {
        val a = ((color ushr 24) * factor).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    private class LiquidPanelDrawable(
        private val radiusPx: Float,
        private val topTint: Int,
        private val bottomTint: Int,
        private val borderPx: Float,
        private val chromatic: Boolean,
        private val accentColor: Int
    ) : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val prismPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderPx * 2.1f
        }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderPx
        }
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            val inset = borderPx * 1.1f
            rect.set(
                b.left + inset,
                b.top + inset,
                b.right - inset,
                b.bottom - inset
            )
            val r = radiusPx.coerceAtMost(minOf(rect.width(), rect.height()) / 2f)

            // Clear watery glass body
            fillPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(topTint, bottomTint, adjustAlpha(topTint, 0.9f)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, r, r, fillPaint)

            // Internal convex glass dome sheen
            sheenPaint.shader = RadialGradient(
                rect.left + rect.width() * 0.25f,
                rect.top + rect.height() * 0.14f,
                maxOf(rect.width(), rect.height()) * 0.9f,
                intArrayOf(0x48FFFFFF, 0x16FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, r, r, sheenPaint)

            // Prismatic chromatic dispersion rim (cyan -> pink -> amber -> mint -> cyan)
            if (chromatic) {
                prismPaint.shader = SweepGradient(
                    rect.centerX(),
                    rect.centerY(),
                    intArrayOf(
                        0x997FE7FF.toInt(),
                        0x88B89BFF.toInt(),
                        0x99FF87D6.toInt(),
                        0x99FFE38D.toInt(),
                        0x9987FFCD.toInt(),
                        0x997FE7FF.toInt()
                    ),
                    null
                )
                canvas.drawRoundRect(rect, r, r, prismPaint)
            }

            // Crisp Fresnel white specular top-edge highlight
            rimPaint.shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(0xCCFFFFFF.toInt(), accentColor, 0x77FFFFFF),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, r, r, rimPaint)
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            sheenPaint.alpha = alpha
            prismPaint.alpha = alpha
            rimPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            rimPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
