package com.bubbleapps

import android.content.Context
import android.util.Base64
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID

object Engine {
    const val PORT = 27184
    const val VERSION = 16

    fun token(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
        val existing = prefs.getString("srv_token", null)
        if (!existing.isNullOrEmpty()) return existing
        val generated = UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString("srv_token", generated).apply()
        return generated
    }

    fun ping(token: String): Int {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", PORT), 600)
                s.soTimeout = 1000
                val os = s.getOutputStream()
                os.write("$token PING\n".toByteArray(StandardCharsets.UTF_8))
                os.flush()
                val line = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8)).readLine()
                    ?: return 0
                if (line.startsWith("PONG")) {
                    line.removePrefix("PONG").trim().toIntOrNull() ?: 1
                } else {
                    0
                }
            }
        } catch (_: Throwable) {
            0
        }
    }

    fun cmd(token: String, cmd: String): String? {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", PORT), 1000)
                s.soTimeout = 3000
                val os = s.getOutputStream()
                os.write("$token $cmd\n".toByteArray(StandardCharsets.UTF_8))
                os.flush()
                BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8)).readLine()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun quit(token: String) {
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", PORT), 500)
                s.soTimeout = 500
                val os = s.getOutputStream()
                os.write("$token QUIT\n".toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }
        }
    }

    fun decodeB64(b64: String): String {
        return String(Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP), StandardCharsets.UTF_8)
    }

    fun encodeB64(text: String): String {
        return Base64.encodeToString(text.toByteArray(StandardCharsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
    }
}
