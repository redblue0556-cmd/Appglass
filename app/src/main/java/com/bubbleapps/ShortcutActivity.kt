package com.bubbleapps

import android.app.Activity
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast

class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val comp = intent.getStringExtra("component").orEmpty()
        val label = intent.getStringExtra("label") ?: "Aplikasi"
        if (comp.isNotEmpty()) {
            val cn = ComponentName.unflattenFromString(comp)
            val installed = if (cn != null) {
                runCatching {
                    packageManager.getActivityInfo(cn, 0)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
            if (!installed) {
                Toast.makeText(this, "$label sudah tidak terpasang", Toast.LENGTH_SHORT).show()
            } else {
                BubbleService.open(this, comp, label)
            }
        }
        finish()
    }
}
