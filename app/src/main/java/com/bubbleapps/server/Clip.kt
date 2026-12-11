package com.bubbleapps.server

import android.annotation.SuppressLint
import android.content.ClipData
import android.os.IBinder

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Clip {
    private val clipboard: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "clipboard") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.content.IClipboard\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            BubbleServer.log("IClipboard gagal: ${t.message}")
            null
        }
    }

    fun getPrimaryText(): String? {
        val service = clipboard ?: return null
        return try {
            val methods = service.javaClass.methods.filter { it.name == "getPrimaryClip" }
            for (m in methods) {
                val p = m.parameterTypes
                val clip = try {
                    when (p.size) {
                        1 -> m.invoke(service, "com.android.shell")
                        2 -> m.invoke(service, "com.android.shell", 0)
                        3 -> m.invoke(service, "com.android.shell", null, 0)
                        4 -> m.invoke(service, "com.android.shell", null, 0, 0)
                        else -> null
                    }
                } catch (_: Throwable) {
                    null
                } as? ClipData
                if (clip != null && clip.itemCount > 0) {
                    return clip.getItemAt(0)?.text?.toString()
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun setPrimaryText(text: String): Boolean {
        val service = clipboard ?: return false
        val clip = ClipData.newPlainText("bubble", text)
        return try {
            val methods = service.javaClass.methods.filter { it.name == "setPrimaryClip" }
            for (m in methods) {
                val p = m.parameterTypes
                try {
                    when (p.size) {
                        2 -> {
                            m.invoke(service, clip, "com.android.shell")
                            return true
                        }
                        3 -> {
                            m.invoke(service, clip, "com.android.shell", 0)
                            return true
                        }
                        4 -> {
                            m.invoke(service, clip, "com.android.shell", null, 0)
                            return true
                        }
                        5 -> {
                            m.invoke(service, clip, "com.android.shell", null, 0, 0)
                            return true
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }
}
