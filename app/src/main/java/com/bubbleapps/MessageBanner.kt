package com.bubbleapps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class MessageBanner(
    private val ctx: Context,
    private val wm: WindowManager
) {
    private val main = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var hideRunnable: Runnable? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show(icon: Drawable?, title: String, text: String, onTap: () -> Unit) {
        main.post {
            dismissNow()
            val dp = { v: Float -> Glass.dp(ctx, v) }
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Glass.card(ctx, 22f, 0x620C1738, 0xCCFFFFFF.toInt())
                setPadding(dp(14f), dp(12f), dp(16f), dp(12f))
                elevation = dp(12f).toFloat()
            }

            val iconView = ImageView(ctx).apply {
                setImageDrawable(icon)
            }
            card.addView(iconView, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
                marginEnd = dp(12f)
            })

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
            val titleTv = TextView(ctx).apply {
                this.text = title
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 14f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                paint.isFakeBoldText = true
            }
            val bodyTv = TextView(ctx).apply {
                this.text = text
                setTextColor(0xCCFFFFFF.toInt())
                textSize = 13f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            textCol.addView(titleTv)
            textCol.addView(bodyTv)
            card.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            var downX = 0f
            var downY = 0f
            var moved = false
            card.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (abs(dx) > dp(10f) || dy < -dp(10f)) {
                            moved = true
                            v.translationX = dx
                            if (dy < 0) v.translationY = dy
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (moved && (abs(dx) > dp(60f) || dy < -dp(40f))) {
                            dismissNow()
                        } else if (!moved) {
                            StarOverlayEffect.burstAtScreen(ctx, wm, ev.rawX, ev.rawY)
                            dismissNow()
                            onTap()
                        } else {
                            v.animate().translationX(0f).translationY(0f).setDuration(150).start()
                        }
                        true
                    }
                    else -> false
                }
            }

            val maxW = (Glass.screenSize(ctx, wm).x - dp(24f)).coerceAtMost(dp(420f))
            val lp = WindowManager.LayoutParams(
                maxW,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(40f)
            }
            Glass.applyWindowBlur(lp, dp(20f))

            try {
                wm.addView(card, lp)
                root = card
                card.alpha = 0f
                card.translationY = -dp(20f).toFloat()
                card.animate().alpha(1f).translationY(0f).setDuration(200).start()
                val r = Runnable { dismissNow() }
                hideRunnable = r
                main.postDelayed(r, 4200L)
            } catch (t: Throwable) {
                Log.w("BubbleNotif", "banner: ${t.message}")
            }
        }
    }

    fun dismiss() {
        main.post { dismissNow() }
    }

    private fun dismissNow() {
        hideRunnable?.let { main.removeCallbacks(it) }
        hideRunnable = null
        val v = root ?: return
        root = null
        runCatching { wm.removeView(v) }
    }
}
