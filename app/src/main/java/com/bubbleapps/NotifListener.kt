package com.bubbleapps

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.abs

class NotifListener : NotificationListenerService() {
    data class Content(val title: String, val text: String)

    inner class AppBubble(
        val pkg: String,
        val label: String,
        private val icon: Drawable?,
        private val onTap: () -> Unit,
        private val onDismiss: () -> Unit
    ) {
        private val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val dp = { v: Float -> Glass.dp(this@NotifListener, v) }
        private val size = dp(58f)
        private val container = FrameLayout(this@NotifListener)
        private val badge = TextView(this@NotifListener)
        private var unread = 1
        private var lp: WindowManager.LayoutParams? = null
        private var added = false

        @SuppressLint("ClickableViewAccessibility")
        fun show(index: Int) {
            if (added) return
            val bg = ImageView(this@NotifListener).apply {
                setImageDrawable(GlassBubbleDrawable())
            }
            container.addView(bg, FrameLayout.LayoutParams(size, size))

            val appIv = ImageView(this@NotifListener).apply {
                setImageDrawable(icon)
                val p = dp(12f)
                setPadding(p, p, p, p)
            }
            container.addView(appIv, FrameLayout.LayoutParams(size, size))

            badge.apply {
                text = unread.toString()
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 11f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                background = Glass.pill(this@NotifListener, 0xFFE53935.toInt(), 0xFFFFFFFF.toInt())
                setPadding(dp(5f), dp(1f), dp(5f), dp(1f))
            }
            container.addView(
                badge,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                )
            )

            val metrics = Glass.screenSize(this@NotifListener, wm)
            val params = WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = metrics.x - size - dp(12f)
                y = dp(180f) + index * dp(68f)
            }
            lp = params

            var startX = 0
            var startY = 0
            var downRx = 0f
            var downRy = 0f
            var moved = false
            container.setOnTouchListener { _, ev ->
                val cur = lp ?: return@setOnTouchListener false
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = cur.x
                        startY = cur.y
                        downRx = ev.rawX
                        downRy = ev.rawY
                        moved = false
                        StarOverlayEffect.bounce(container)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (ev.rawX - downRx).toInt()
                        val dy = (ev.rawY - downRy).toInt()
                        if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) moved = true
                        if (moved) {
                            cur.x = startX + dx
                            cur.y = syBounds(cur, dy, startY)
                            runCatching { wm.updateViewLayout(container, cur) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            StarOverlayEffect.burstAtScreen(this@NotifListener, wm, ev.rawX, ev.rawY)
                            onTap()
                        } else if (abs(ev.rawX - downRx) > dp(90f)) {
                            StarOverlayEffect.burstAtScreen(this@NotifListener, wm, ev.rawX, ev.rawY)
                            onDismiss()
                        }
                        true
                    }
                    else -> false
                }
            }

            runCatching {
                wm.addView(container, params)
                added = true
                Log.d("BubbleNotif", "balon pesan: $pkg")
            }
        }

        fun increment() {
            unread++
            badge.text = if (unread > 99) "99+" else unread.toString()
        }

        fun remove() {
            if (!added) return
            added = false
            runCatching { wm.removeView(container) }
        }

        private fun syBounds(cur: WindowManager.LayoutParams, dy: Int, startY: Int): Int {
            val scr = Glass.screenSize(this@NotifListener, wm)
            return (startY + dy).coerceIn(dp(24f), (scr.y - size - dp(24f)).coerceAtLeast(dp(48f)))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val bubbles = LinkedHashMap<String, AppBubble>()
    private val lastTexts = HashMap<String, String>()
    private var banner: MessageBanner? = null

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshActive()
        }
    }

    override fun onListenerConnected() {
        instance = this
        Log.d("BubbleNotif", "pendengar notifikasi tersambung")
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        banner = MessageBanner(this, wm)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOnReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenOnReceiver, filter)
        }
        refreshActive()
    }

    override fun onListenerDisconnected() {
        instance = null
        Log.d("BubbleNotif", "pendengar notifikasi terputus")
        runCatching { unregisterReceiver(screenOnReceiver) }
        main.post {
            banner?.dismiss()
            bubbles.values.forEach { it.remove() }
            bubbles.clear()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        handlePosted(item)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        main.post {
            val stillHas = runCatching {
                activeNotifications?.any { it.packageName == pkg && isChatNotif(it) } ?: false
            }.getOrDefault(false)
            if (!stillHas) {
                bubbles.remove(pkg)?.remove()
            }
        }
    }

    private fun refreshActive() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        for (sbn in active) {
            handlePosted(sbn)
        }
    }

    private fun handlePosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (!cardsOn(this)) {
            Log.d("BubbleNotif", "lewati: kartu dimatikan")
            return
        }
        if (!isChatNotif(sbn)) return

        val n = sbn.notification ?: return
        val channelId = n.channelId.orEmpty()
        if (hidePopupOn(this) && channelId.isNotEmpty()) {
            PopupControl.lowerChannel(this, pkg, channelId)
        }

        if (BubbleService.isPackageOpen(pkg)) {
            Log.d("BubbleNotif", "lewati: jendelanya sedang terbuka")
            return
        }

        val content = extractContent(n)
        if (content.text.isEmpty() && content.title.isEmpty()) {
            Log.d("BubbleNotif", "lewati: tanpa isi")
            return
        }

        val key = "${sbn.key}|${content.title}|${content.text}"
        if (lastTexts[pkg] == key) {
            Log.d("BubbleNotif", "lewati: isi sama")
            return
        }
        lastTexts[pkg] = key
        NotifStore.put(pkg, n.contentIntent)

        val pm = packageManager
        val appLabel = runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)
        val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

        Log.d("BubbleNotif", "tampilkan kartu $pkg")
        main.post {
            if (!Settings.canDrawOverlays(this)) return@post
            banner?.show(icon, content.title.ifEmpty { appLabel }, content.text) {
                openFromBubble(pkg, appLabel)
            }
            val existing = bubbles[pkg]
            if (existing != null) {
                existing.increment()
            } else {
                val bubble = AppBubble(
                    pkg = pkg,
                    label = appLabel,
                    icon = icon,
                    onTap = { openFromBubble(pkg, appLabel) },
                    onDismiss = {
                        bubbles.remove(pkg)?.remove()
                    }
                )
                bubbles[pkg] = bubble
                bubble.show(bubbles.size - 1)
            }
        }
    }

    private fun openFromBubble(pkg: String, label: String) {
        bubbles.remove(pkg)?.remove()
        BubbleService.openNotif(this, pkg, label, sbnId = 0)
    }

    private fun isChatNotif(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false
        if (n.category == Notification.CATEGORY_CALL) return false
        val tpl = n.extras.getString("android.template").orEmpty()
        if (tpl.contains("MessagingStyle")) return true
        val pkg = sbn.packageName.orEmpty()
        if (!CHAT_PKGS.contains(pkg)) return false
        val ch = n.channelId.orEmpty()
        if (SKIP_CHANNEL_RE.containsMatchIn(ch)) return false
        return CHAT_CHANNEL_RE.containsMatchIn(ch) || ch.isEmpty() || n.category == Notification.CATEGORY_MESSAGE
    }

    private fun extractContent(n: Notification): Content {
        val e = n.extras
        val conv = e.getCharSequence("android.conversationTitle")?.toString().orEmpty()
        val title = e.getCharSequence("android.title")?.toString().orEmpty()
        val bigText = e.getCharSequence("android.bigText")?.toString().orEmpty()
        val text = e.getCharSequence("android.text")?.toString().orEmpty()
        val body = bigText.ifEmpty { text }
        val finalTitle = if (conv.isNotEmpty() && title.isNotEmpty() && conv != title) {
            "$conv: $title"
        } else {
            title.ifEmpty { conv }
        }
        return Content(finalTitle, body)
    }

    companion object {
        @Volatile
        private var instance: NotifListener? = null

        private val CHAT_PKGS = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.instagram.android",
            "com.instagram.lite",
            "com.facebook.orca",
            "com.facebook.mlite",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill"
        )

        private val SKIP_CHANNEL_RE = Regex(
            "(?i)(comment|like|follow|live|story|stories|mention|remind|alert|recommend|video_push|digg|highlight|shopping|connection|request|join|backup|critical|inactive|call|voip)"
        )
        private val CHAT_CHANNEL_RE = Regex(
            "(?i)(chat|messag|msg|direct|dms|_dm|conversation|im_push|individual)"
        )

        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty()
            val target = ComponentName(ctx, NotifListener::class.java).flattenToString()
            return enabled.split(':').any { it.equals(target, ignoreCase = true) || it.contains(NotifListener::class.java.name) }
        }

        fun cardsOn(ctx: Context): Boolean =
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getBoolean("notif_cards", false)

        fun setCards(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putBoolean("notif_cards", on).apply()
        }

        fun hidePopupOn(ctx: Context): Boolean =
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).getBoolean("hide_sys_popup", false)

        fun setHidePopup(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putBoolean("hide_sys_popup", on).apply()
            PopupControl.applyAll(ctx, on)
        }

        fun clearBubble(pkg: String) {
            instance?.let { svc ->
                svc.main.post { svc.bubbles.remove(pkg)?.remove() }
            }
        }

        fun rebind(ctx: Context) {
            thread(isDaemon = true, name = "bubble-rebind") {
                val token = Engine.token(ctx)
                val comp = ComponentName(ctx, NotifListener::class.java).flattenToString()
                val res = Engine.cmd(token, "RELISTEN $comp")
                Log.d("BubbleNotif", "rebind: $res")
            }
        }

        fun postSample(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel("bubble_test_popup", "Pesan contoh", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
            val style = if (Build.VERSION.SDK_INT >= 28) {
                val me = Person.Builder().setName("Saya").build()
                val aldi = Person.Builder().setName("Aldi").build()
                Notification.MessagingStyle(me)
                    .setConversationTitle("Aldi")
                    .addMessage("Udah siap mabar?", System.currentTimeMillis() - 180_000L, aldi)
                    .addMessage("Woy, buruan login \uD83D\uDD25", System.currentTimeMillis() - 120_000L, aldi)
                    .addMessage("Gas rank sekarang!", System.currentTimeMillis() - 60_000L, aldi)
                    .addMessage("Gw tungguin di lobby ya", System.currentTimeMillis(), aldi)
            } else {
                @Suppress("DEPRECATION")
                Notification.MessagingStyle("Saya")
                    .setConversationTitle("Aldi")
                    .addMessage("Udah siap mabar?", System.currentTimeMillis() - 180_000L, "Aldi")
                    .addMessage("Woy, buruan login \uD83D\uDD25", System.currentTimeMillis() - 120_000L, "Aldi")
                    .addMessage("Gas rank sekarang!", System.currentTimeMillis() - 60_000L, "Aldi")
                    .addMessage("Gw tungguin di lobby ya", System.currentTimeMillis(), "Aldi")
            }

            val notif = Notification.Builder(ctx, "bubble_test_popup")
                .setSmallIcon(R.drawable.ic_notif)
                .setStyle(style)
                .setAutoCancel(true)
                .build()
            nm.notify(9901, notif)
        }
    }
}
