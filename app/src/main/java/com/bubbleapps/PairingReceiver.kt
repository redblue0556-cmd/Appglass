package com.bubbleapps

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("code")?.toString()?.trim()
        if (!code.isNullOrEmpty()) {
            onCode?.invoke(code)
        }
    }

    companion object {
        @Volatile
        var onCode: ((String) -> Unit)? = null
    }
}
