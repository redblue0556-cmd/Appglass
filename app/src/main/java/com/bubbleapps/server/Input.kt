package com.bubbleapps.server

import android.annotation.SuppressLint
import android.hardware.input.InputManager
import android.view.InputEvent

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Input {
    private var lastErrorLogTime = 0L

    private val inputTarget: Any? by lazy {
        try {
            val global = Class.forName("android.hardware.input.InputManagerGlobal")
            global.getMethod("getInstance").invoke(null)
        } catch (_: Throwable) {
            try {
                val im = InputManager::class.java
                im.getMethod("getInstance").invoke(null)
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun inject(ev: InputEvent, displayId: Int): Boolean {
        if (System.getenv("BUBBLE_TEST_DENY") == "1") {
            BubbleServer.log("uji: injeksi ditolak")
            return false
        }
        return try {
            try {
                InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
                    .invoke(ev, displayId)
            } catch (_: Throwable) {
            }
            val target = inputTarget ?: return false
            val m = target.javaClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            m.invoke(target, ev, 0) as? Boolean ?: true
        } catch (t: Throwable) {
            val now = System.currentTimeMillis()
            if (now - lastErrorLogTime > 2000L) {
                lastErrorLogTime = now
                BubbleServer.log("inject gagal: ${t.cause?.message ?: t.message}")
            }
            false
        }
    }
}
