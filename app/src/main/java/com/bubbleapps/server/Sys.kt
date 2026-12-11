package com.bubbleapps.server

import android.annotation.SuppressLint
import android.content.Context

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Sys {
    fun systemContext(): Context? {
        return try {
            val atClass = Class.forName("android.app.ActivityThread")
            val m = atClass.getMethod("systemMain")
            val thread = m.invoke(null)
            val getCtx = atClass.getMethod("getSystemContext")
            getCtx.invoke(thread) as? Context
        } catch (_: Throwable) {
            try {
                val atClass = Class.forName("android.app.ActivityThread")
                val f = atClass.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }
                val current = f.get(null)
                val getCtx = atClass.getMethod("getSystemContext")
                getCtx.invoke(current) as? Context
            } catch (_: Throwable) {
                null
            }
        }
    }
}
