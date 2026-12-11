package com.bubbleapps

import android.content.Context
import android.util.Base64
import kotlin.concurrent.thread

object PopupControl {
    private val NEVER_LOWER_RE = Regex(
        "(?i)(call|voip|ring|video_?chat|av_|incoming|alarm|remind|foreground|fgs|service|live|stage|emergency|critical|alert|meeting|schedule|event|birthday|memories|upload|download|backup|sync)"
    )
    private val NON_CHAT_RE = Regex(
        "(?i)(comment|like|follow|story|stories|mention|recommend|video_push|digg|highlight|shopping|connection|request|join|inactive)"
    )
    private val CHAT_RE = Regex(
        "(?i)(chat|messag|msg|direct|dms|_dm|conversation|im_push|individual)"
    )

    fun applyAll(ctx: Context, hide: Boolean) {
        val prefs = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
        if (!hide) {
            val saved = prefs.getStringSet("lowered_channels", emptySet()).orEmpty().toList()
            if (saved.isEmpty()) return
            thread(isDaemon = true, name = "bubble-popup-restore") {
                val token = Engine.token(ctx)
                for (entry in saved) {
                    val idx = entry.indexOf('|')
                    if (idx <= 0) continue
                    val pkg = entry.substring(0, idx)
                    val chId = entry.substring(idx + 1)
                    val b64 = Base64.encodeToString(chId.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
                    Engine.cmd(token, "CHANIMP $pkg $b64 4")
                }
                prefs.edit().remove("lowered_channels").apply()
            }
            return
        }

        val pkgs = prefs.getStringSet("seen_chat_pkgs", emptySet()).orEmpty().toList()
        if (pkgs.isEmpty()) return
        thread(isDaemon = true, name = "bubble-popup-lower") {
            val token = Engine.token(ctx)
            val lowered = prefs.getStringSet("lowered_channels", emptySet()).orEmpty().toMutableSet()
            for (pkg in pkgs) {
                val resp = Engine.cmd(token, "CHANS $pkg") ?: continue
                if (!resp.startsWith("OK ")) continue
                val items = resp.removePrefix("OK ").split('\t')
                for (item in items) {
                    val parts = item.split(':')
                    if (parts.size < 3) continue
                    val chId = runCatching { Engine.decodeB64(parts[0]) }.getOrNull() ?: continue
                    val imp = parts[1].toIntOrNull() ?: continue
                    val name = runCatching { Engine.decodeB64(parts[2]) }.getOrDefault("")
                    val combined = "$chId $name"
                    if (imp >= 4 && !NEVER_LOWER_RE.containsMatchIn(combined) &&
                        !NON_CHAT_RE.containsMatchIn(combined) &&
                        CHAT_RE.containsMatchIn(combined)
                    ) {
                        val b64 = Base64.encodeToString(chId.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
                        val r = Engine.cmd(token, "CHANIMP $pkg $b64 3")
                        if (r == "OK") {
                            lowered.add("$pkg|$chId")
                        }
                    }
                }
            }
            prefs.edit().putStringSet("lowered_channels", lowered).apply()
        }
    }

    fun lowerChannel(ctx: Context, pkg: String, channelId: String) {
        if (channelId.isEmpty()) return
        if (NEVER_LOWER_RE.containsMatchIn(channelId) || NON_CHAT_RE.containsMatchIn(channelId)) return
        val prefs = ctx.getSharedPreferences("bubble", Context.MODE_PRIVATE)
        val seen = prefs.getStringSet("seen_chat_pkgs", emptySet()).orEmpty().toMutableSet()
        seen.add(pkg)
        prefs.edit().putStringSet("seen_chat_pkgs", seen).apply()

        thread(isDaemon = true, name = "bubble-popup-chan") {
            val token = Engine.token(ctx)
            val b64 = Base64.encodeToString(channelId.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
            val res = Engine.cmd(token, "CHANIMP $pkg $b64 3")
            if (res == "OK") {
                val lowered = prefs.getStringSet("lowered_channels", emptySet()).orEmpty().toMutableSet()
                lowered.add("$pkg|$channelId")
                prefs.edit().putStringSet("lowered_channels", lowered).apply()
            }
        }
    }
}
