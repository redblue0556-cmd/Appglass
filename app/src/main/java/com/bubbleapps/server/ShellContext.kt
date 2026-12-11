package com.bubbleapps.server

import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Process

class ShellContext(base: Context) : ContextWrapper(base) {
    override fun getOpPackageName(): String = "com.android.shell"

    override fun getPackageName(): String = "com.android.shell"

    override fun getAttributionSource(): AttributionSource {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AttributionSource.Builder(Process.myUid())
                .setPackageName("com.android.shell")
                .build()
        } else {
            super.getAttributionSource()
        }
    }
}
