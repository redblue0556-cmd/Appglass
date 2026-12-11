package com.bubbleapps

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.widget.Toast

object Shortcuts {
    fun pin(ctx: Context, component: String, label: String, icon: Drawable?) {
        val sm = ctx.getSystemService(ShortcutManager::class.java)
        if (sm == null || !sm.isRequestPinShortcutSupported) {
            Toast.makeText(ctx, "Launcher HP ini tidak mendukung pintasan dari aplikasi", Toast.LENGTH_LONG).show()
            return
        }
        val launchIntent = Intent(ctx, ShortcutActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("component", component)
            putExtra("label", label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val bmp = drawableToBitmap(icon)
        val info = ShortcutInfo.Builder(ctx, "bubble:$component")
            .setShortLabel(label)
            .setLongLabel("$label (jendela mengambang)")
            .setIcon(Icon.createWithBitmap(bmp))
            .setIntent(launchIntent)
            .build()

        val ok = sm.requestPinShortcut(info, null)
        if (ok) {
            Toast.makeText(
                ctx,
                "Pintasan $label dikirim ke layar utama. Kalau tidak muncul, izinkan \"Pintasan layar utama\" untuk GlassFloat di Info aplikasi → Izin lainnya.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(ctx, "Gagal membuat pintasan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun drawableToBitmap(d: Drawable?): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        if (d != null) {
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
        }
        return bmp
    }
}
