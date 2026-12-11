package com.bubbleapps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.Locale
import kotlin.concurrent.thread

object Report {
    fun touchBlockedGuide(): String {
        val m = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val b = Build.BRAND.lowercase(Locale.ROOT)
        return when {
            m.contains("xiaomi") || b.contains("xiaomi") || b.contains("redmi") || b.contains("poco") ->
                "HP Xiaomi / Redmi / POCO memblokir sentuhan dari debug nirkabel.\n\n1. Buka Opsi pengembang.\n2. Nyalakan \"Debug USB (Setelan keamanan)\" / \"USB debugging (Security settings)\". Biasanya perlu login akun Mi & ada kartu SIM.\n3. Kembali ke GlassFloat, ketuk \"Mulai ulang mesin\"."
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") ||
                b.contains("oppo") || b.contains("realme") || b.contains("oneplus") ->
                "HP Oppo / Realme / OnePlus memblokir sentuhan dari debug nirkabel.\n\n1. Buka Opsi pengembang.\n2. Nyalakan \"Nonaktifkan pemantauan izin\" / \"Disable permission monitoring\".\n3. Kembali ke GlassFloat, ketuk \"Mulai ulang mesin\"."
            else ->
                "Sistem HP ini memblokir sentuhan dari debug nirkabel.\n\n1. Buka Opsi pengembang, cari setelan yang mengizinkan debug USB mengontrol HP / simulasi input (namanya beda-beda tiap merek), lalu nyalakan.\n2. Kembali ke GlassFloat, ketuk \"Mulai ulang mesin\".\n\nKalau tidak ketemu, salin laporan (Pengaturan → Salin laporan) dan kirim ke pembuat aplikasi."
        }
    }

    fun copy(ctx: Context, note: String = "") {
        val main = Handler(Looper.getMainLooper())
        Toast.makeText(ctx, "Menyiapkan laporan…", Toast.LENGTH_SHORT).show()
        thread(isDaemon = true, name = "bubble-report") {
            val token = Engine.token(ctx)
            val resp = Engine.cmd(token, "LOG")
            val serverLog = when {
                resp == null -> "mesin tidak menjawab (belum nyala / mati)"
                resp.startsWith("OK ") -> runCatching { Engine.decodeB64(resp.substring(3).trim()) }
                    .getOrElse { "log rusak: ${it.message}" }
                else -> resp
            }
            val versionName = runCatching {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            }.getOrDefault("?")
            val fullReport = buildString {
                append("Laporan GlassFloat ").append(versionName)
                append(" (mesin v").append(Engine.VERSION).append(")\nHP: ")
                append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                append("\nAndroid ").append(Build.VERSION.RELEASE)
                append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
                if (note.isNotEmpty()) append(note).append('\n')
                append("--- log mesin ---\n")
                append(serverLog)
            }
            main.post {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("Laporan GlassFloat", fullReport))
                Toast.makeText(
                    ctx,
                    "Laporan disalin — tempel di komentar / chat ke pembuat aplikasi",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
