package com.bubbleapps

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.concurrent.thread

class AppPicker(
    private val ctx: Context,
    private val wm: WindowManager,
    private val onPick: (String, String) -> Unit,
    private val onClosed: () -> Unit
) {
    data class App(val label: String, val component: String, val icon: Drawable)

    private inner class Adapter : BaseAdapter() {
        var items: List<App> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getCount(): Int = items.size
        override fun getItem(position: Int): App = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val dp = { v: Float -> Glass.dp(ctx, v) }
            val cell = (convertView as? LinearLayout) ?: LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6f), dp(10f), dp(6f), dp(10f))
                val iv = ImageView(ctx).apply { id = View.generateViewId() }
                addView(iv, LinearLayout.LayoutParams(dp(44f), dp(44f)))
                val tv = TextView(ctx).apply {
                    id = View.generateViewId()
                    setTextColor(0xEEFFFFFF.toInt())
                    textSize = 11.5f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6f), 0, 0)
                }
                addView(tv, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
            }
            val app = items[position]
            val iv = cell.getChildAt(0) as ImageView
            val tv = cell.getChildAt(1) as TextView
            iv.setImageDrawable(app.icon)
            tv.text = app.label
            return cell
        }
    }

    private var root: FrameLayout? = null
    private var allApps: List<App> = emptyList()
    private val mainAdapter = Adapter()
    private val recentAdapter = Adapter()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (root != null) return
        val dp = { v: Float -> Glass.dp(ctx, v) }

        val backdrop = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    close()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(0x88040714.toInt())
            setOnClickListener { close() }
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.card(ctx, 26f, 0x580C1738, 0xCCFFFFFF.toInt())
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            isClickable = true
        }

        val header = TextView(ctx).apply {
            text = "Buka di jendela mengambang"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            paint.isFakeBoldText = true
            setPadding(dp(4f), 0, 0, dp(10f))
        }
        card.addView(header)

        val searchBox = EditText(ctx).apply {
            hint = "Cari aplikasi…"
            setHintTextColor(0x80FFFFFF.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            background = Glass.pill(ctx, 0x1EFFFFFF, 0x33FFFFFF)
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            isSingleLine = true
        }
        card.addView(searchBox, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10f) })

        val recentLabel = TextView(ctx).apply {
            text = "Terakhir dipakai"
            setTextColor(0x997FE7FF.toInt())
            textSize = 12f
            paint.isFakeBoldText = true
            visibility = View.GONE
            setPadding(dp(4f), 0, 0, dp(4f))
        }
        card.addView(recentLabel)

        val recentGrid = GridView(ctx).apply {
            numColumns = 4
            adapter = recentAdapter
            visibility = View.GONE
            setOnItemClickListener { _, view, pos, _ ->
                val app = recentAdapter.items[pos]
                triggerViewBurst(view)
                pick(app)
            }
        }
        card.addView(recentGrid, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(86f)
        ))

        val statusTv = TextView(ctx).apply {
            text = "Memuat aplikasi…"
            setTextColor(0xAAFFFFFF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(18f), 0, dp(18f))
        }
        card.addView(statusTv)

        val grid = GridView(ctx).apply {
            numColumns = 4
            adapter = mainAdapter
            setOnItemClickListener { _, view, pos, _ ->
                val app = mainAdapter.items[pos]
                triggerViewBurst(view)
                pick(app)
            }
        }
        card.addView(grid, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                mainAdapter.items = if (q.isEmpty()) allApps else allApps.filter {
                    it.label.lowercase(Locale.ROOT).contains(q)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        val bounds = Glass.screenSize(ctx, wm)
        val cardW = (bounds.x - dp(32f)).coerceAtMost(dp(420f))
        val cardH = (bounds.y * 0.72f).toInt().coerceAtMost(dp(580f))
        backdrop.addView(card, FrameLayout.LayoutParams(cardW, cardH, Gravity.CENTER))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        Glass.applyWindowBlur(lp, dp(24f))
        wm.addView(backdrop, lp)
        root = backdrop

        thread(isDaemon = true, name = "bubble-picker") {
            val loaded = loadAll(ctx)
            val recents = loadRecents(ctx, loaded)
            backdrop.post {
                allApps = loaded
                mainAdapter.items = loaded
                statusTv.visibility = View.GONE
                if (recents.isNotEmpty()) {
                    recentAdapter.items = recents
                    recentLabel.visibility = View.VISIBLE
                    recentGrid.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun triggerViewBurst(view: View?) {
        if (view == null) return
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        StarOverlayEffect.burstAtScreen(
            ctx,
            wm,
            loc[0] + view.width / 2f,
            loc[1] + view.height / 2f
        )
    }

    private fun pick(app: App) {
        recordRecent(ctx, app.component)
        close()
        onPick(app.component, app.label)
    }

    fun close() {
        val v = root ?: return
        root = null
        runCatching { wm.removeView(v) }
        onClosed()
    }

    companion object {
        fun loadAll(ctx: Context): List<App> {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val selfPkg = ctx.packageName
            return resolved
                .filter { it.activityInfo.packageName != selfPkg }
                .map { ri ->
                    val comp = "${ri.activityInfo.packageName}/${ri.activityInfo.name}"
                    val label = ri.loadLabel(pm).toString()
                    val icon = ri.loadIcon(pm)
                    App(label, comp, icon)
                }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
        }

        fun loadRecents(ctx: Context, all: List<App>): List<App> {
            val raw = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
                .getString("recent_apps", "")
                .orEmpty()
            if (raw.isEmpty()) return emptyList()
            val byComp = all.associateBy { it.component }
            return raw.split('\n').mapNotNull { byComp[it] }.take(4)
        }

        fun recordRecent(ctx: Context, component: String) {
            val prefs = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
            val existing = prefs.getString("recent_apps", "").orEmpty()
                .split('\n')
                .filter { it.isNotEmpty() && it != component }
            val updated = (listOf(component) + existing).take(4).joinToString("\n")
            prefs.edit().putString("recent_apps", updated).apply()
        }
    }
}
