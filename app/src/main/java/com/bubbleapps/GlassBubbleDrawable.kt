package com.bubbleapps

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable

class GlassBubbleDrawable : Drawable() {
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val prismOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val prismInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var phaseDeg = 0f

    fun setPhase(deg: Float) {
        phaseDeg = deg
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = (minOf(b.width(), b.height()) / 2f) * 0.90f

        // Soft floating shadow
        shadowPaint.shader = RadialGradient(
            cx,
            cy + r * 0.10f,
            r * 1.10f,
            intArrayOf(0x36000000, 0x16000000, 0x00000000),
            floatArrayOf(0.68f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + r * 0.08f, r * 1.08f, shadowPaint)

        // Crystal-clear liquid lens core
        fillPaint.shader = RadialGradient(
            cx - r * 0.18f,
            cy - r * 0.22f,
            r * 1.15f,
            intArrayOf(0x2EFFFFFF, 0x14B8EAFF, 0x3AFFFFFF),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)

        // Outer chromatic rainbow dispersion band (like optical glass refraction)
        val prismSweep = SweepGradient(
            cx,
            cy,
            intArrayOf(
                0xDE5CE1FF.toInt(),
                0xDEFF6CE0.toInt(),
                0xDEFFDF6E.toInt(),
                0xDE6AFFC4.toInt(),
                0xDE887CFF.toInt(),
                0xDE5CE1FF.toInt()
            ),
            null
        )
        matrix.setRotate(phaseDeg, cx, cy)
        prismSweep.setLocalMatrix(matrix)

        prismOuterPaint.strokeWidth = (r * 0.14f).coerceAtLeast(3f)
        prismOuterPaint.shader = prismSweep
        canvas.drawCircle(cx, cy, r - prismOuterPaint.strokeWidth * 0.45f, prismOuterPaint)

        // Inner opposing prism fringe for dual refraction depth
        val innerSweep = SweepGradient(
            cx,
            cy,
            intArrayOf(
                0x88FFE680.toInt(),
                0x8868F0FF.toInt(),
                0x88FF7AE2.toInt(),
                0x88FFE680.toInt()
            ),
            null
        )
        matrix.setRotate(-phaseDeg * 0.7f + 45f, cx, cy)
        innerSweep.setLocalMatrix(matrix)
        prismInnerPaint.strokeWidth = (r * 0.06f).coerceAtLeast(1.5f)
        prismInnerPaint.shader = innerSweep
        canvas.drawCircle(cx, cy, r * 0.87f, prismInnerPaint)

        // Crisp white Fresnel specular edge
        rimPaint.strokeWidth = (r * 0.045f).coerceAtLeast(1.5f)
        rimPaint.color = 0xE6FFFFFF.toInt()
        canvas.drawCircle(cx, cy, r - rimPaint.strokeWidth * 0.5f, rimPaint)

        // Specular dome highlight top-left
        sheenPaint.shader = RadialGradient(
            cx - r * 0.32f,
            cy - r * 0.36f,
            r * 0.68f,
            intArrayOf(0x90FFFFFF.toInt(), 0x26FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 0.94f, sheenPaint)

        // Sharp droplet glint dot
        glintPaint.color = 0xDDFFFFFF.toInt()
        canvas.drawCircle(cx - r * 0.38f, cy - r * 0.40f, (r * 0.11f).coerceAtLeast(2.5f), glintPaint)
    }

    override fun setAlpha(alpha: Int) {
        shadowPaint.alpha = alpha
        fillPaint.alpha = alpha
        prismOuterPaint.alpha = alpha
        prismInnerPaint.alpha = alpha
        rimPaint.alpha = alpha
        sheenPaint.alpha = alpha
        glintPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
