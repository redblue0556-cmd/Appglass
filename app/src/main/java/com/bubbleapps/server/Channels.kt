package com.bubbleapps.server

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.os.IBinder

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Channels {
    private val nm: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "notification") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.app.INotificationManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (_: Throwable) {
            null
        }
    }

    fun list(pkg: String, uid: Int): List<NotificationChannel> {
        val service = nm ?: return emptyList()
        return try {
            val m = service.javaClass.methods.firstOrNull { it.name == "getNotificationChannelsForPackage" }
                ?: return emptyList()
            val parceled = when (m.parameterTypes.size) {
                3 -> m.invoke(service, pkg, uid, false)
                2 -> m.invoke(service, pkg, uid)
                else -> null
            } ?: return emptyList()
            val getList = parceled.javaClass.getMethod("getList")
            @Suppress("UNCHECKED_CAST")
            (getList.invoke(parceled) as? List<NotificationChannel>) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun setImportance(pkg: String, uid: Int, channelId: String, importance: Int): Boolean {
        val service = nm ?: return false
        val ch = list(pkg, uid).firstOrNull { it.id == channelId } ?: return false
        ch.importance = importance
        return try {
            val m = service.javaClass.methods.firstOrNull { it.name == "updateNotificationChannelForPackage" }
                ?: return false
            when (m.parameterTypes.size) {
                3 -> m.invoke(service, pkg, uid, ch)
                2 -> m.invoke(service, pkg, ch)
                else -> return false
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
