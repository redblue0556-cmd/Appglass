package com.bubbleapps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Slim glowing liquid-glass handle pinned flush to the left or right screen edge
 * that adapts cleanly to portrait and landscape orientations and expands into a
 * quick floating app sidebar drawer when tapped or swiped inward.
 */
class EdgeSidebar(
    private val ctx: Context,
    private val wm: WindowManager,
    private val onOpenApp: (component: String, label: String) -> Unit
) {
    private val prefs = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
    private val touchW = dp(18f)
    private val touchH = dp(86f)
    private var visible = false

    private val handleView = View(ctx).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xCCFFFFFF.toInt(), 0xE67FE7FF.toInt(), 0xCCFFFFFF.toInt())
        ).apply {
            cornerRadius = dp(99f).toFloat()
            setStroke(dp(0.8f).coerceAtLeast(1), 0xEEFFFFFF.toInt())
        }
        elevation = dp(4f).toFloat()
    }

    private val root = FrameLayout(ctx)
    private var handleLp = createHandleLp()
    private var drawerRoot: FrameLayout? = null
    private var cachedApps: List<AppPicker.App> = emptyList()

    private fun dp(v: Float): Int = Glass.dp(ctx, v)

    private fun createHandleLp(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            touchW,
            touchH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (!visible) {
            root.removeAllViews()
            val onRight = prefs.getBoolean("edge_right", false)
            val handleLpInner = FrameLayout.LayoutParams(
                dp(4.5f),
                dp(68f),
                (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            ).apply {
                if (onRight) marginEnd = dp(2f) else marginStart = dp(2f)
            }
            root.addView(handleView, handleLpInner)

            var sx = 0
            var sy = 0
            var rx = 0f
            var ry = 0f
            var draggedVertical = false
            var swipedInward = false

            root.setOnTouchListener { _, ev ->
                val scr = Glass.screenSize(ctx, wm)
                val rightSide = prefs.getBoolean("edge_right", false)
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = handleLp.x
                        sy = handleLp.y
                        rx = ev.rawX
                        ry = ev.rawY
                        draggedVertical = false
                        swipedInward = false
                        handleView.animate().scaleX(1.35f).scaleY(1.06f).setDuration(80L).start()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - rx
                        val dy = ev.rawY - ry
                        val inward = if (rightSide) -dx else dx
                        if (inward > dp(24f) && abs(dx) > abs(dy)) {
                            swipedInward = true
                            handleView.animate().scaleX(1f).scaleY(1f).setDuration(80L).start()
                            openDrawer()
                            return@setOnTouchListener true
                        }
                        if (abs(dy) > dp(8f) || abs(dx) > dp(28f)) {
                            draggedVertical = true
                        }
                        if (draggedVertical && !swipedInward) {
                            handleLp.x = (sx + dx.toInt()).coerceIn(0, (scr.x - touchW).coerceAtLeast(0))
                            handleLp.y = (sy + dy.toInt()).coerceIn(dp(28f), (scr.y - touchH - dp(28f)).coerceAtLeast(dp(32f)))
                            runCatching { wm.updateViewLayout(root, handleLp) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        handleView.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
                        if (swipedInward) return@setOnTouchListener true
                        if (!draggedVertical && ev.actionMasked == MotionEvent.ACTION_UP) {
                            openDrawer()
                        } else {
                            val toRight = (handleLp.x + touchW / 2) > (scr.x / 2)
                            val availH = (scr.y - touchH - dp(56f)).coerceAtLeast(1)
                            val yRatio = ((handleLp.y - dp(28f)).toFloat() / availH).coerceIn(0f, 1f)
                            prefs.edit()
                                .putBoolean("edge_right", toRight)
                                .putFloat("edge_y_ratio", yRatio)
                                .apply()
                            alignHandleVisual(toRight)
                            snapToEdge()
                        }
                        true
                    }
                    else -> false
                }
            }

            snapToEdge(addIfNeeded = true)
            preloadApps()
        } else {
            reposition()
        }
    }

    fun reposition() {
        if (!visible) return
        alignHandleVisual(prefs.getBoolean("edge_right", false))
        snapToEdge(addIfNeeded = false)
        if (drawerRoot != null) {
            closeDrawer()
            openDrawer()
        }
    }

    fun hide() {
        closeDrawer()
        if (visible) {
            visible = false
            runCatching { wm.removeView(root) }
        }
    }

    private fun alignHandleVisual(onRight: Boolean) {
        val lp = handleView.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
        lp.marginStart = if (onRight) 0 else dp(2f)
        lp.marginEnd = if (onRight) dp(2f) else 0
        handleView.layoutParams = lp
    }

    private fun snapToEdge(addIfNeeded: Boolean = false) {
        val scr = Glass.screenSize(ctx, wm)
        val onRight = prefs.getBoolean("edge_right", false)
        val yRatio = prefs.getFloat("edge_y_ratio", 0.34f).coerceIn(0f, 1f)
        val minY = dp(32f)
        val maxY = (scr.y - touchH - dp(32f)).coerceAtLeast(minY)
        handleLp.x = if (onRight) (scr.x - touchW).coerceAtLeast(0) else 0
        handleLp.y = (minY + ((maxY - minY) * yRatio)).toInt()

        if (addIfNeeded && !visible) {
            runCatching {
                wm.addView(root, handleLp)
                visible = true
            }
        } else if (visible) {
            runCatching { wm.updateViewLayout(root, handleLp) }
        }
    }

    private fun preloadApps() {
        thread(isDaemon = true, name = "glass-edge-apps") {
            val loaded = AppPicker.loadAll(ctx)
            cachedApps = loaded
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openDrawer() {
        if (drawerRoot != null) return
        val onRight = prefs.getBoolean("edge_right", false)
        val scr = Glass.screenSize(ctx, wm)
        val isLandscape = scr.x > scr.y

        val backdrop = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closeDrawer()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(0x36040A1A)
            setOnClickListener { closeDrawer() }
        }

        val drawerW = if (isLandscape) dp(240f) else dp(122f)
        val drawerMaxH = if (isLandscape) (scr.y - dp(36f)).coerceAtLeast(dp(200f)) else (scr.y * 0.72f).toInt().coerceAtLeast(dp(260f))

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.card(ctx, 24f, 0x560B1532, 0xCCFFFFFF.toInt())
            setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
            isClickable = true
        }

        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                listContainer,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val allBtn = TextView(ctx).apply {
            text = "Semua Aplikasi"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 11.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            background = Glass.pill(ctx, 0x2CFFFFFF, 0x88FFFFFF.toInt())
            setPadding(dp(8f), dp(7f), dp(8f), dp(7f))
            setOnClickListener {
                closeDrawer()
                AppPicker(
                    ctx = ctx,
                    wm = wm,
                    onPick = { comp, label -> onOpenApp(comp, label) },
                    onClosed = {}
                ).show()
            }
        }
        card.addView(
            allBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
        )

        val cardLp = FrameLayout.LayoutParams(
            drawerW,
            drawerMaxH,
            (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
        ).apply {
            if (onRight) marginEnd = dp(10f) else marginStart = dp(10f)
        }
        backdrop.addView(card, cardLp)

        val winLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        Glass.applyWindowBlur(winLp, dp(18f))

        runCatching {
            wm.addView(backdrop, winLp)
            drawerRoot = backdrop
            card.alpha = 0f
            card.translationX = (if (onRight) dp(24f) else -dp(24f)).toFloat()
            card.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(110L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        val populate = { list: List<AppPicker.App> ->
            val recents = AppPicker.loadRecents(ctx, list)
            val recentComps = recents.map { it.component }.toSet()
            val ordered = (recents + list.filterNot { recentComps.contains(it.component) }).take(24)

            listContainer.removeAllViews()
            for (app in ordered) {
                val item = LinearLayout(ctx).apply {
                    orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                    gravity = if (isLandscape) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
                    setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
                    val iv = ImageView(ctx).apply {
                        setImageDrawable(app.icon)
                    }
                    addView(
                        iv,
                        LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
                            if (isLandscape) marginEnd = dp(10f)
                        }
                    )
                    val tv = TextView(ctx).apply {
                        text = app.label
                        setTextColor(0xF0FFFFFF.toInt())
                        textSize = 11f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = if (isLandscape) Gravity.START else Gravity.CENTER
                        if (!isLandscape) setPadding(0, dp(4f), 0, 0)
                    }
                    addView(
                        tv,
                        LinearLayout.LayoutParams(
                            if (isLandscape) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            if (isLandscape) 1f else 0f
                        )
                    )
                    setOnClickListener {
                        closeDrawer()
                        onOpenApp(app.component, app.label)
                    }
                }
                listContainer.addView(
                    item,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }
        }

        if (cachedApps.isNotEmpty()) {
            populate(cachedApps)
        } else {
            thread(isDaemon = true, name = "glass-edge-load") {
                val loaded = AppPicker.loadAll(ctx)
                cachedApps = loaded
                backdrop.post {
                    if (drawerRoot === backdrop) populate(loaded)
                }
            }
        }
    }

    private fun closeDrawer() {
        val v = drawerRoot ?: return
        drawerRoot = null
        runCatching { wm.removeView(v) }
    }
}
