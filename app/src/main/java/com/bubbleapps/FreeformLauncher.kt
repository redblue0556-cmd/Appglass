package com.bubbleapps

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.WindowManager

/**
 * Launches apps directly in Android's native Freeform / floating multi-window mode
 * across Android 8 (API 26) through the latest Android without requiring ADB or PC setup.
 */
object FreeformLauncher {
    private const val WINDOWING_MODE_FREEFORM = 5
    private var launchOffsetStep = 0

    fun launchFloating(
        ctx: Context,
        comp: String,
        label: String,
        allowMultipleTasks: Boolean = false
    ): Boolean {
        val cn = ComponentName.unflattenFromString(comp)
        val pkg = comp.substringBefore('/')
        val intent = if (cn != null) {
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = cn
            }
        } else {
            ctx.packageManager.getLaunchIntentForPackage(pkg)
        } ?: return false

        var flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        if (allowMultipleTasks) {
            flags = flags or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        }
        intent.addFlags(flags)

        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val scr = Glass.screenSize(ctx, wm)
        val isLandscape = scr.x > scr.y
        val winW = if (isLandscape) (scr.x * 0.46f).toInt() else (scr.x * 0.82f).toInt()
        val winH = if (isLandscape) (scr.y * 0.80f).toInt() else (scr.y * 0.58f).toInt()

        val step = launchOffsetStep % 4
        launchOffsetStep++
        val shift = Glass.dp(ctx, 18f * step)

        val minX = Glass.dp(ctx, 10f)
        val minY = Glass.dp(ctx, 36f)
        val maxLeft = (scr.x - winW - minX).coerceAtLeast(minX)
        val maxTop = (scr.y - winH - minY).coerceAtLeast(minY)
        val left = (((scr.x - winW) / 2) + shift).coerceIn(minX, maxLeft)
        val top = (((scr.y - winH) / 3) + shift).coerceIn(minY, maxTop)
        val bounds = Rect(left, top, left + winW, top + winH)

        val opts = ActivityOptions.makeBasic().apply {
            setLaunchBounds(bounds)
            if (Build.VERSION.SDK_INT >= 28) {
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(this, WINDOWING_MODE_FREEFORM)
                }
            } else {
                runCatching {
                    val m = ActivityOptions::class.java.getMethod(
                        "setLaunchStackId",
                        Int::class.javaPrimitiveType
                    )
                    m.invoke(this, 2)
                }
            }
        }

        return try {
            ctx.startActivity(intent, opts.toBundle())
            true
        } catch (t: Throwable) {
            Log.w("BubbleApps", "freeform launch fallback for $label: ${t.message}")
            runCatching {
                val fallback = Intent(intent).apply {
                    setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }
}
