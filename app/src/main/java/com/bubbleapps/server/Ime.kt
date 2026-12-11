package com.bubbleapps.server

import android.annotation.SuppressLint
import android.os.IBinder

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Ime {
    private val clientDisplayRegex = Regex("""mCurClient=ClientState\{[^}]*mSelfReportedDisplayId=(\d+)""")
    private val shownRegex = Regex("""mInputShown=(true|false)""")

    private val wm: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "window") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.view.IWindowManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            BubbleServer.log("IWindowManager gagal: ${t.message}")
            null
        }
    }

    fun setDisplayImePolicy(displayId: Int, policy: Int) {
        val service = wm ?: return
        try {
            val m = service.javaClass.getMethod(
                "setDisplayImePolicy",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            m.invoke(service, displayId, policy)
            val label = if (policy == 2) "sistem ditahan (HP miring)" else "di layar HP"
            BubbleServer.log("display $displayId: keyboard $label")
        } catch (t: Throwable) {
            BubbleServer.log("setDisplayImePolicy gagal: ${t.cause?.message ?: t.message}")
        }
    }

    fun isKeyboardShownForDisplay(displayId: Int): Boolean {
        val out = BubbleServer.sh("dumpsys", "input_method")
        val dispMatch = clientDisplayRegex.find(out) ?: return false
        val activeDisplay = dispMatch.groupValues[1].toIntOrNull() ?: return false
        if (activeDisplay != displayId) return false
        val shownMatch = shownRegex.find(out) ?: return false
        return shownMatch.groupValues[1] == "true"
    }
}
