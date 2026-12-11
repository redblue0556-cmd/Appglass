package com.bubbleapps.server

import android.annotation.SuppressLint
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Power {
    private val pm: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "power") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.os.IPowerManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            BubbleServer.log("IPowerManager gagal: ${t.message}")
            null
        }
    }

    fun acquireWakeLock(displayId: Int): IBinder? {
        val service = pm ?: return null
        val token = Binder()
        return try {
            val methods = service.javaClass.methods.filter { it.name == "acquireWakeLock" }
            for (m in methods) {
                val p = m.parameterTypes
                try {
                    when (p.size) {
                        7 -> {
                            m.invoke(
                                service,
                                token,
                                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                                "bubbleapps:display",
                                "com.android.shell",
                                null,
                                null,
                                displayId
                            )
                            BubbleServer.log("display $displayId: wake lock aktif (7 argumen)")
                            return token
                        }
                        6 -> {
                            m.invoke(
                                service,
                                token,
                                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                                "bubbleapps:display",
                                "com.android.shell",
                                null,
                                null
                            )
                            BubbleServer.log("display $displayId: wake lock aktif (6 argumen)")
                            return token
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            null
        } catch (t: Throwable) {
            BubbleServer.log("wake lock display $displayId gagal: ${t.message}")
            null
        }
    }

    fun releaseWakeLock(token: IBinder?) {
        if (token == null) return
        val service = pm ?: return
        try {
            val m = service.javaClass.methods.firstOrNull { it.name == "releaseWakeLock" } ?: return
            when (m.parameterTypes.size) {
                2 -> m.invoke(service, token, 0)
                1 -> m.invoke(service, token)
            }
        } catch (t: Throwable) {
            BubbleServer.log("lepas wake lock gagal: ${t.message}")
        }
    }

    fun isInteractive(): Boolean {
        val service = pm ?: return true
        return try {
            val m = service.javaClass.getMethod("isInteractive")
            m.invoke(service) as? Boolean ?: true
        } catch (_: Throwable) {
            true
        }
    }
}
