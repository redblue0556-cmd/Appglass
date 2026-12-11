package com.bubbleapps.server

import android.annotation.SuppressLint
import android.os.IBinder

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Rotation {
    private val dm: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "display") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.hardware.display.IDisplayManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            BubbleServer.log("IDisplayManager gagal: ${t.message}")
            null
        }
    }

    fun getRotation(displayId: Int): Int {
        val service = dm ?: return 0
        return try {
            val info = service.javaClass.getMethod("getDisplayInfo", Int::class.javaPrimitiveType)
                .invoke(service, displayId) ?: return 0
            val rotField = info.javaClass.getField("rotation")
            rotField.getInt(info)
        } catch (_: Throwable) {
            0
        }
    }
}
