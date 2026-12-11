package com.bubbleapps

import android.app.PendingIntent
import java.util.concurrent.ConcurrentHashMap

object NotifStore {
    private val intents = ConcurrentHashMap<String, PendingIntent>()

    fun put(pkg: String, pi: PendingIntent?) {
        if (pi != null) {
            intents[pkg] = pi
        }
    }

    fun take(pkg: String): PendingIntent? = intents.remove(pkg)

    fun get(pkg: String): PendingIntent? = intents[pkg]
}
