package com.bubbleapps

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.LinkedHashMap
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

class BubbleService : Service() {

    data class Saved(val comp: String, val label: String)
    data class NotifApp(val pkg: String, val label: String, val icon: Drawable?)

    private inner class CloseTarget {
        private val size = dp(64f)
        private val root = FrameLayout(this@BubbleService).apply {
            background = Glass.pill(this@BubbleService, 0xCC2A0B18.toInt(), 0xAAFF5252.toInt())
            visibility = View.GONE
            val iv = ImageView(this@BubbleService).apply {
                setImageResource(R.drawable.ic_close)
            }
            addView(iv, FrameLayout.LayoutParams(dp(28f), dp(28f), Gravity.CENTER))
        }
        private var added = false
        private val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(36f)
        }

        fun show() {
            if (!added) {
                runCatching {
                    wm.addView(root, lp)
                    added = true
                }
            }
            root.visibility = View.VISIBLE
        }

        fun hide() {
            root.visibility = View.GONE
        }

        fun isOver(rawX: Float, rawY: Float): Boolean {
            if (root.visibility != View.VISIBLE) return false
            val loc = IntArray(2)
            root.getLocationOnScreen(loc)
            val cx = loc[0] + size / 2f
            val cy = loc[1] + size / 2f
            return abs(rawX - cx) < size && abs(rawY - cy) < size
        }

        fun highlight(active: Boolean) {
            root.scaleX = if (active) 1.22f else 1f
            root.scaleY = if (active) 1.22f else 1f
        }

        fun destroy() {
            if (added) {
                added = false
                runCatching { wm.removeView(root) }
            }
        }
    }

    private inner class Launcher {
        private val size = dp(52f)
        private val root = FrameLayout(this@BubbleService)
        private var picker: AppPicker? = null
        private var added = false
        private val prefs = getSharedPreferences("bubble", Context.MODE_PRIVATE)
        private val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        @SuppressLint("ClickableViewAccessibility")
        fun show() {
            if (added) return
            val bg = ImageView(this@BubbleService).apply {
                setImageDrawable(GlassBubbleDrawable())
            }
            root.addView(bg, FrameLayout.LayoutParams(size, size))

            val icon = ImageView(this@BubbleService).apply {
                setImageResource(R.drawable.ic_launcher_foreground)
                val p = dp(6f)
                setPadding(p, p, p, p)
            }
            root.addView(icon, FrameLayout.LayoutParams(size, size))

            val screen = screenSize()
            val rightSide = prefs.getBoolean("launcher_right", true)
            lp.x = if (rightSide) screen.x - size - dp(8f) else dp(8f)
            lp.y = prefs.getInt("launcher_y", screen.y / 3).coerceIn(dp(48f), screen.y - size - dp(48f))

            var sx = 0
            var sy = 0
            var rx = 0f
            var ry = 0f
            var moved = false
            root.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = lp.x
                        sy = lp.y
                        rx = ev.rawX
                        ry = ev.rawY
                        moved = false
                        StarOverlayEffect.bounce(root)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (ev.rawX - rx).toInt()
                        val dy = (ev.rawY - ry).toInt()
                        if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) {
                            moved = true
                            closeTarget.show()
                        }
                        if (moved) {
                            lp.x = sx + dx
                            lp.y = sy + dy
                            runCatching { wm.updateViewLayout(root, lp) }
                            closeTarget.highlight(closeTarget.isOver(ev.rawX, ev.rawY))
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        closeTarget.highlight(false)
                        closeTarget.hide()
                        if (!moved) {
                            StarOverlayEffect.burstAtScreen(this@BubbleService, wm, ev.rawX, ev.rawY)
                            openPicker()
                        } else if (closeTarget.isOver(ev.rawX, ev.rawY)) {
                            StarOverlayEffect.burstAtScreen(this@BubbleService, wm, ev.rawX, ev.rawY)
                            setLauncherOn(this@BubbleService, false)
                            hide()
                            refreshForeground()
                        } else {
                            val scr = screenSize()
                            val toRight = lp.x + size / 2 > scr.x / 2
                            lp.x = if (toRight) scr.x - size - dp(8f) else dp(8f)
                            lp.y = lp.y.coerceIn(dp(48f), scr.y - size - dp(48f))
                            prefs.edit()
                                .putBoolean("launcher_right", toRight)
                                .putInt("launcher_y", lp.y)
                                .apply()
                            runCatching { wm.updateViewLayout(root, lp) }
                        }
                        true
                    }
                    else -> false
                }
            }

            runCatching {
                wm.addView(root, lp)
                added = true
            }
        }

        private fun openPicker() {
            if (picker != null) return
            picker = AppPicker(
                ctx = this@BubbleService,
                wm = wm,
                onPick = { comp, label ->
                    openApp(comp, label, launch = true, notif = false)
                },
                onClosed = {
                    picker = null
                }
            ).also { it.show() }
        }

        fun hide() {
            picker?.close()
            picker = null
            if (added) {
                added = false
                runCatching { wm.removeView(root) }
            }
        }
    }

    private inner class Bubble(
        private val owner: FloatWindow,
        private val icon: Drawable?,
        val open: () -> Unit
    ) {
        private val size = dp(58f)
        private val root = FrameLayout(this@BubbleService)
        private val badge = TextView(this@BubbleService)
        private var unread = 0
        private var added = false
        private val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        @SuppressLint("ClickableViewAccessibility")
        fun show(index: Int) {
            if (added) {
                root.visibility = View.VISIBLE
                return
            }
            val bg = ImageView(this@BubbleService).apply {
                setImageDrawable(GlassBubbleDrawable())
            }
            root.addView(bg, FrameLayout.LayoutParams(size, size))

            val iv = ImageView(this@BubbleService).apply {
                setImageDrawable(icon)
                val p = dp(12f)
                setPadding(p, p, p, p)
            }
            root.addView(iv, FrameLayout.LayoutParams(size, size))

            badge.apply {
                visibility = View.GONE
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 11f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                background = Glass.pill(this@BubbleService, 0xFFE53935.toInt(), 0xFFFFFFFF.toInt())
                setPadding(dp(5f), dp(1f), dp(5f), dp(1f))
            }
            root.addView(
                badge,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                )
            )

            val scr = screenSize()
            lp.x = scr.x - size - dp(10f)
            lp.y = dp(120f) + index * dp(68f)

            var sx = 0
            var sy = 0
            var rx = 0f
            var ry = 0f
            var moved = false
            root.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = lp.x
                        sy = lp.y
                        rx = ev.rawX
                        ry = ev.rawY
                        moved = false
                        StarOverlayEffect.bounce(root)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (ev.rawX - rx).toInt()
                        val dy = (ev.rawY - ry).toInt()
                        if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) {
                            moved = true
                            closeTarget.show()
                        }
                        if (moved) {
                            lp.x = sx + dx
                            lp.y = sy + dy
                            runCatching { wm.updateViewLayout(root, lp) }
                            closeTarget.highlight(closeTarget.isOver(ev.rawX, ev.rawY))
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        closeTarget.highlight(false)
                        closeTarget.hide()
                        if (!moved) {
                            Log.d("BubbleApps", "balon diketuk: ${owner.comp} unread=$unread")
                            StarOverlayEffect.burstAtScreen(this@BubbleService, wm, ev.rawX, ev.rawY)
                            unread = 0
                            badge.visibility = View.GONE
                            open()
                        } else if (closeTarget.isOver(ev.rawX, ev.rawY)) {
                            StarOverlayEffect.burstAtScreen(this@BubbleService, wm, ev.rawX, ev.rawY)
                            owner.close()
                        } else {
                            val s = screenSize()
                            val toRight = lp.x + size / 2 > s.x / 2
                            lp.x = if (toRight) s.x - size - dp(10f) else dp(10f)
                            lp.y = lp.y.coerceIn(dp(48f), s.y - size - dp(48f))
                            runCatching { wm.updateViewLayout(root, lp) }
                        }
                        true
                    }
                    else -> false
                }
            }

            runCatching {
                wm.addView(root, lp)
                added = true
            }
        }

        fun hide() {
            if (added) {
                root.visibility = View.GONE
            }
        }

        fun destroy() {
            if (added) {
                added = false
                runCatching { wm.removeView(root) }
            }
        }
    }

    private inner class FloatWindow(
        val comp: String,
        val label: String,
        private val icon: Drawable?,
        private val token: String,
        private val launch: Boolean = true
    ) {
        private val root = FrameLayout(this@BubbleService)
        private val statusTv = TextView(this@BubbleService)
        private val kbBar = LinearLayout(this@BubbleService)
        private val kbInput = EditText(this@BubbleService)
        private val surfaceView = SurfaceView(this@BubbleService)
        private var remote: RemoteApp? = null
        private var bubble: Bubble? = null
        private var minimized = false
        private var closed = false
        private var surfaceReady = false
        private var virtW = 720
        private var virtH = 1280

        private val lp: WindowManager.LayoutParams

        init {
            val scr = screenSize()
            val winW = (scr.x * 0.84f).toInt().coerceIn(dp(280f), dp(460f))
            val winH = (scr.y * 0.66f).toInt().coerceIn(dp(360f), dp(680f))
            virtW = (winW * 1.15f).toInt().coerceIn(540, 1080)
            virtH = (winH * 1.15f).toInt().coerceIn(720, 1920)

            lp = WindowManager.LayoutParams(
                winW,
                winH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (scr.x - winW) / 2
                y = (scr.y - winH) / 3
            }

            Glass.applyWindowBlur(lp, dp(22f))
            buildUi(winW, winH)
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun buildUi(winW: Int, winH: Int) {
            root.background = Glass.card(this@BubbleService, 24f, 0x480A1432, 0xCCFFFFFF.toInt())
            root.clipToOutline = true
            root.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(24f).toFloat())
                }
            }

            val col = LinearLayout(this@BubbleService).apply {
                orientation = LinearLayout.VERTICAL
            }

            // Title bar
            val titleBar = LinearLayout(this@BubbleService).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(0x28FFFFFF)
                setPadding(dp(12f), dp(8f), dp(8f), dp(8f))
            }

            val ivIcon = ImageView(this@BubbleService).apply {
                setImageDrawable(icon)
            }
            titleBar.addView(ivIcon, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply {
                marginEnd = dp(8f)
            })

            val titleTv = TextView(this@BubbleService).apply {
                text = label
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 13.5f
                paint.isFakeBoldText = true
                isSingleLine = true
            }
            titleBar.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            fun barBtn(resId: Int, desc: String, onClick: () -> Unit): ImageButton {
                return ImageButton(this@BubbleService).apply {
                    setImageResource(resId)
                    contentDescription = desc
                    background = null
                    setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                    setOnClickListener { view ->
                        val loc = IntArray(2)
                        view.getLocationOnScreen(loc)
                        StarOverlayEffect.bounce(view)
                        StarOverlayEffect.burstAtScreen(
                            this@BubbleService,
                            wm,
                            loc[0] + view.width / 2f,
                            loc[1] + view.height / 2f
                        )
                        onClick()
                    }
                }
            }

            titleBar.addView(barBtn(R.drawable.ic_back, "Kembali") { remote?.back() })
            titleBar.addView(barBtn(R.drawable.ic_min, "Perkecil") { minimize() })
            titleBar.addView(barBtn(R.drawable.ic_close, "Tutup") { close() })

            // Drag handle on title bar
            var dsx = 0
            var dsy = 0
            var drx = 0f
            var dry = 0f
            titleBar.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dsx = lp.x
                        dsy = lp.y
                        drx = ev.rawX
                        dry = ev.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = dsx + (ev.rawX - drx).toInt()
                        lp.y = dsy + (ev.rawY - dry).toInt()
                        runCatching { wm.updateViewLayout(root, lp) }
                        closeTarget.show()
                        closeTarget.highlight(closeTarget.isOver(ev.rawX, ev.rawY))
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        closeTarget.highlight(false)
                        closeTarget.hide()
                        if (closeTarget.isOver(ev.rawX, ev.rawY)) {
                            close()
                        }
                        true
                    }
                    else -> false
                }
            }

            col.addView(titleBar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            // Video surface area
            val contentFrame = FrameLayout(this@BubbleService)
            surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    surfaceReady = true
                    remote?.setSurface(holder.surface)
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    remote?.setSurface(holder.surface)
                }

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    surfaceReady = false
                    remote?.setSurface(null)
                }
            })

            surfaceView.setOnTouchListener { v, ev ->
                val r = remote ?: return@setOnTouchListener true
                val vw = v.width.coerceAtLeast(1)
                val vh = v.height.coerceAtLeast(1)
                val sx = ev.x * virtW / vw
                val sy = ev.y * virtH / vh
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> r.down(sx, sy)
                    MotionEvent.ACTION_MOVE -> r.move(sx, sy)
                    MotionEvent.ACTION_UP -> r.up(sx, sy)
                    MotionEvent.ACTION_CANCEL -> r.cancel()
                }
                true
            }
            contentFrame.addView(surfaceView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))

            statusTv.apply {
                text = "Membuka $label…"
                setTextColor(0xEEFFFFFF.toInt())
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
                setBackgroundColor(0xAA070B22.toInt())
            }
            contentFrame.addView(statusTv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))

            // Corner resize grip
            val resizeGrip = View(this@BubbleService).apply {
                background = Glass.pill(this@BubbleService, 0x667FE7FF, 0xAAFFFFFF.toInt())
            }
            var rsW = 0
            var rsH = 0
            var rrx = 0f
            var rry = 0f
            resizeGrip.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        rsW = lp.width
                        rsH = lp.height
                        rrx = ev.rawX
                        rry = ev.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.width = (rsW + (ev.rawX - rrx).toInt()).coerceIn(dp(240f), screenSize().x - dp(16f))
                        lp.height = (rsH + (ev.rawY - rry).toInt()).coerceIn(dp(300f), screenSize().y - dp(80f))
                        runCatching { wm.updateViewLayout(root, lp) }
                        true
                    }
                    else -> false
                }
            }
            contentFrame.addView(resizeGrip, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.BOTTOM or Gravity.END).apply {
                bottomMargin = dp(4f)
                marginEnd = dp(4f)
            })

            col.addView(contentFrame, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))

            // Live typing keyboard bar (for landscape or blocked IME)
            kbBar.apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(0xD80C1538.toInt())
                setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
                visibility = View.GONE
            }
            kbInput.apply {
                hint = "Ketik di sini…"
                setHintTextColor(0x88FFFFFF.toInt())
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 13.5f
                imeOptions = EditorInfo.IME_ACTION_SEND
                isSingleLine = true
                background = Glass.pill(this@BubbleService, 0x22FFFFFF, 0x44FFFFFF)
                setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            }
            var lastTyped = ""
            kbInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val now = s?.toString().orEmpty()
                    if (now.startsWith(lastTyped) && now.length > lastTyped.length) {
                        val delta = now.substring(lastTyped.length)
                        remote?.text(delta)
                    } else if (lastTyped.startsWith(now) && now.length < lastTyped.length) {
                        repeat(lastTyped.length - now.length) { remote?.delete() }
                    } else if (now != lastTyped) {
                        repeat(lastTyped.length) { remote?.delete() }
                        if (now.isNotEmpty()) remote?.text(now)
                    }
                    lastTyped = now
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            val delBtn = barBtn(R.drawable.ic_del, "Hapus") { remote?.delete() }
            val enterBtn = barBtn(R.drawable.ic_enter, "Enter") { remote?.enter() }
            val sendBtn = barBtn(R.drawable.ic_send, "Kirim") {
                val txt = kbInput.text?.toString().orEmpty()
                if (txt.isNotEmpty()) {
                    lastTyped = ""
                    kbInput.setText("")
                }
                remote?.enter()
                setKeyboardBar(false)
            }
            kbBar.addView(kbInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            kbBar.addView(delBtn)
            kbBar.addView(enterBtn)
            kbBar.addView(sendBtn)
            col.addView(kbBar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            root.addView(col)
        }

        fun show() {
            runCatching { wm.addView(root, lp) }
            val densityDpi = resources.displayMetrics.densityDpi.coerceIn(240, 480)
            val app = RemoteApp(
                token = token,
                component = comp,
                w = virtW,
                h = virtH,
                dpi = densityDpi,
                launch = launch,
                onRotation = { rot ->
                    val scr = screenSize()
                    if (rot == 1 || rot == 3) {
                        lp.width = (scr.x * 0.92f).toInt()
                        lp.height = (lp.width * 9f / 16f).roundToInt().coerceAtLeast(dp(220f))
                    } else {
                        lp.width = (scr.x * 0.84f).toInt().coerceIn(dp(280f), dp(460f))
                        lp.height = (scr.y * 0.66f).toInt().coerceIn(dp(360f), dp(680f))
                    }
                    runCatching { wm.updateViewLayout(root, lp) }
                },
                onExit = {
                    close()
                },
                onKeyboard = { showKb ->
                    setKeyboardBar(showKb)
                },
                onInputDenied = {
                    statusTv.text = "${Report.touchBlockedGuide()}\n\nTutup jendela ini lalu buka lagi dari GlassFloat."
                    statusTv.visibility = View.VISIBLE
                    statusTv.setOnClickListener { Report.copy(this@BubbleService, "input_denied") }
                },
                onState = { msg, ready ->
                    if (ready) {
                        main.postDelayed({
                            if (!closed && (remote?.frames ?: 0) > 0) {
                                statusTv.visibility = View.GONE
                            }
                        }, 400L)
                    } else {
                        statusTv.text = msg
                        statusTv.visibility = View.VISIBLE
                    }
                }
            )
            remote = app
            if (surfaceReady) {
                app.setSurface(surfaceView.holder.surface)
            }
            app.start()

            // Watchdog for blank video stream
            main.postDelayed({
                if (!closed && app.frames == 0) {
                    statusTv.text = "Gambar $label belum muncul.\n\nKetuk di sini untuk menyalin laporan, lalu kirim ke pembuat GlassFloat."
                    statusTv.visibility = View.VISIBLE
                    statusTv.setOnClickListener {
                        Report.copy(this@BubbleService, "Aplikasi: $comp (gambar tidak muncul)")
                    }
                } else if (!closed) {
                    statusTv.visibility = View.GONE
                }
            }, 4500L)
        }

        private fun setKeyboardBar(show: Boolean) {
            if (show) {
                lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                kbBar.visibility = View.VISIBLE
                runCatching { wm.updateViewLayout(root, lp) }
                kbInput.requestFocus()
                val imm = getSystemService(InputMethodManager::class.java)
                imm?.showSoftInput(kbInput, InputMethodManager.SHOW_IMPLICIT)
            } else {
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                kbBar.visibility = View.GONE
                runCatching { wm.updateViewLayout(root, lp) }
            }
        }

        fun minimize() {
            if (minimized || closed) return
            minimized = true
            root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            root.animate().cancel()
            root.animate().scaleX(0.65f).scaleY(0.65f).alpha(0f).setDuration(105L)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        root.setLayerType(View.LAYER_TYPE_NONE, null)
                        root.visibility = View.GONE
                        remote?.sleep()
                        val b = bubble ?: Bubble(this@FloatWindow, icon) {
                            restore()
                        }.also { bubble = it }
                        b.show(windows.values.count { it.minimized })
                    }
                }).start()
        }

        fun restore() {
            if (!minimized || closed) return
            minimized = false
            bubble?.hide()
            root.visibility = View.VISIBLE
            root.scaleX = 0.72f
            root.scaleY = 0.72f
            root.alpha = 0f
            root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            root.animate().cancel()
            root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(115L)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        root.setLayerType(View.LAYER_TYPE_NONE, null)
                        remote?.wake()
                    }
                }).start()
        }

        fun close() {
            if (closed) return
            closed = true
            remote?.close()
            remote = null
            bubble?.destroy()
            bubble = null
            runCatching { wm.removeView(root) }
            onWindowClosed(comp)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var closeTarget: CloseTarget
    private lateinit var launcher: Launcher
    private lateinit var edgeSidebar: EdgeSidebar
    private val windows = LinkedHashMap<String, FloatWindow>()
    private var notifChannelCreated = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        closeTarget = CloseTarget()
        launcher = Launcher()
        edgeSidebar = EdgeSidebar(this, wm) { comp, label ->
            openApp(comp, label, launch = true, notif = false)
        }
        createNotifChannel()
        val fgNotif = buildForegroundNotif("Menyiapkan jendela…")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(FG_ID, fgNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(FG_ID, fgNotif)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan GlassFloat tampil di atas aplikasi lain dulu", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_CLOSE_ALL -> {
                closeAll()
                return START_NOT_STICKY
            }
            ACTION_LAUNCHER -> {
                if (launcherOn(this)) launcher.show() else launcher.hide()
                if (edgeOn(this)) edgeSidebar.show() else edgeSidebar.hide()
                refreshForeground()
                if (shouldStopService()) stopSelf()
                return START_STICKY
            }
            ACTION_EDGE_SYNC -> {
                if (edgeOn(this)) edgeSidebar.show() else edgeSidebar.hide()
                if (launcherOn(this)) launcher.show()
                refreshForeground()
                if (shouldStopService()) stopSelf()
                return START_STICKY
            }
            ACTION_RESTORE -> {
                if (edgeOn(this)) edgeSidebar.show()
                restoreSaved()
                return START_STICKY
            }
            ACTION_OPEN_NOTIF -> {
                val pkg = intent.getStringExtra("package").orEmpty()
                val label = intent.getStringExtra("label") ?: pkg
                val comp = resolveLaunchComp(pkg)
                if (comp != null) {
                    openApp(comp, label, launch = true, notif = true)
                }
            }
            ACTION_OPEN -> {
                val comp = intent.getStringExtra("component").orEmpty()
                val label = intent.getStringExtra("label") ?: "Aplikasi"
                if (comp.isNotEmpty()) {
                    openApp(comp, label, launch = true, notif = false)
                }
            }
            else -> {
                if (launcherOn(this)) launcher.show()
                if (edgeOn(this)) edgeSidebar.show()
            }
        }
        refreshForeground()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (launcherOn(this)) {
            launcher.hide()
            launcher.show()
        }
        if (edgeOn(this)) {
            edgeSidebar.reposition()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        windows.values.toList().forEach { it.close() }
        windows.clear()
        launcher.hide()
        edgeSidebar.hide()
        closeTarget.destroy()
    }

    private fun openApp(comp: String, label: String, launch: Boolean, notif: Boolean) {
        val pkg = comp.substringBefore('/')
        NotifListener.clearBubble(pkg)
        if (!multi(this)) {
            windows.values.filter { it.comp != comp }.toList().forEach { it.close() }
        }
        val existing = windows[comp]
        if (existing != null) {
            existing.restore()
            refreshForeground()
            return
        }

        val icon = runCatching {
            val cn = ComponentName.unflattenFromString(comp)
            if (cn != null) packageManager.getActivityIcon(cn) else packageManager.getApplicationIcon(pkg)
        }.getOrNull()

        val token = Engine.token(this)
        val fw = FloatWindow(comp, label, icon, token, launch)
        windows[comp] = fw
        fw.show()
        AppPicker.recordRecent(this, comp)
        saveSession()
        refreshForeground()
    }

    private fun shouldStopService(): Boolean =
        windows.isEmpty() && !launcherOn(this) && !edgeOn(this)

    private fun onWindowClosed(comp: String) {
        windows.remove(comp)
        saveSession()
        refreshForeground()
        if (shouldStopService()) {
            stopSelf()
        }
    }

    private fun closeAll() {
        windows.values.toList().forEach { it.close() }
        windows.clear()
        saveSession()
        if (shouldStopService()) {
            stopSelf()
        } else {
            refreshForeground()
        }
    }

    private fun saveSession() {
        activePackages = windows.keys.map { it.substringBefore('/') }.toSet()
        val encoded = windows.values.joinToString("\n") { "${it.comp}\t${it.label}" }
        getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putString("session", encoded).apply()
    }

    private fun restoreSaved() {
        val raw = getSharedPreferences("bubble", Context.MODE_PRIVATE).getString("session", "").orEmpty()
        if (raw.isEmpty()) {
            if (launcherOn(this)) launcher.show()
            return
        }
        for (line in raw.split('\n')) {
            val parts = line.split('\t')
            if (parts.size >= 2 && parts[0].isNotEmpty()) {
                openApp(parts[0], parts[1], launch = false, notif = false)
            }
        }
    }

    private fun resolveLaunchComp(pkg: String): String? {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg) ?: return null
        return launchIntent.component?.flattenToString()
    }

    private fun createNotifChannel() {
        if (notifChannelCreated) return
        notifChannelCreated = true
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel("bubble_running", "Jendela mengambang", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
    }

    private fun buildForegroundNotif(sub: String): Notification {
        val closeIntent = Intent(this, BubbleService::class.java).apply { action = ACTION_CLOSE_ALL }
        val closePi = PendingIntent.getService(
            this,
            201,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openMain = PendingIntent.getActivity(
            this,
            202,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, "bubble_running")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("GlassFloat aktif")
            .setContentText(sub)
            .setContentIntent(openMain)
            .addAction(Notification.Action.Builder(null, "Tutup semua", closePi).build())
            .setOngoing(true)
            .build()
    }

    private fun refreshForeground() {
        val sub = when {
            windows.isNotEmpty() -> "${windows.size} jendela terbuka"
            edgeOn(this) -> "Garis sisi layar aktif — geser atau ketuk sisi layar"
            else -> "Gelembung peluncur siap — ketuk untuk membuka aplikasi"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(FG_ID, buildForegroundNotif(sub))
    }

    private fun dp(v: Float): Int = Glass.dp(this, v)

    private fun screenSize(): Point = Glass.screenSize(this, wm)

    companion object {
        private const val FG_ID = 7701
        const val ACTION_OPEN = "com.bubbleapps.OPEN"
        const val ACTION_OPEN_NOTIF = "com.bubbleapps.OPEN_NOTIF"
        const val ACTION_CLOSE_ALL = "com.bubbleapps.CLOSE_ALL"
        const val ACTION_LAUNCHER = "com.bubbleapps.LAUNCHER"
        const val ACTION_EDGE_SYNC = "com.bubbleapps.EDGE_SYNC"
        const val ACTION_RESTORE = "com.bubbleapps.RESTORE"

        @Volatile
        private var activePackages: Set<String> = emptySet()

        fun isPackageOpen(pkg: String): Boolean = activePackages.contains(pkg)

        fun multi(ctx: Context): Boolean =
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getBoolean("multi_window", false)

        fun setMulti(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putBoolean("multi_window", on).apply()
        }

        fun launcherOn(ctx: Context): Boolean =
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getBoolean("launcher_on", false)

        fun setLauncherOn(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putBoolean("launcher_on", on).apply()
            val intent = Intent(ctx, BubbleService::class.java).apply { action = ACTION_LAUNCHER }
            runCatching { ctx.startForegroundService(intent) }
        }

        fun edgeOn(ctx: Context): Boolean =
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getBoolean("edge_bar_on", true)

        fun setEdgeOn(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putBoolean("edge_bar_on", on).apply()
            syncEdgeBar(ctx)
        }

        fun syncEdgeBar(ctx: Context) {
            if (!Settings.canDrawOverlays(ctx)) return
            val intent = Intent(ctx, BubbleService::class.java).apply { action = ACTION_EDGE_SYNC }
            runCatching { ctx.startForegroundService(intent) }
        }

        fun open(ctx: Context, component: String, label: String) {
            val intent = Intent(ctx, BubbleService::class.java).apply {
                action = ACTION_OPEN
                putExtra("component", component)
                putExtra("label", label)
            }
            try {
                ctx.startForegroundService(intent)
            } catch (t: Throwable) {
                Log.w("BubbleApps", "layanan balon tidak bisa dinyalakan: ${t.message}")
            }
        }

        fun openNotif(ctx: Context, pkg: String, label: String, sbnId: Int) {
            val intent = Intent(ctx, BubbleService::class.java).apply {
                action = ACTION_OPEN_NOTIF
                putExtra("package", pkg)
                putExtra("label", label)
                putExtra("notif_id", sbnId)
            }
            runCatching { ctx.startForegroundService(intent) }
        }

        fun restore(ctx: Context) {
            val saved = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getString("session", "")
            if (saved.isNullOrEmpty() && !launcherOn(thisOrCtx(ctx)) && !edgeOn(ctx)) return
            val intent = Intent(ctx, BubbleService::class.java).apply { action = ACTION_RESTORE }
            runCatching { ctx.startForegroundService(intent) }
        }

        private fun thisOrCtx(ctx: Context): Context = ctx
    }
}
