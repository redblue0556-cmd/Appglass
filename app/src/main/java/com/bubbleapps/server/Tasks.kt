package com.bubbleapps.server

import android.annotation.SuppressLint
import android.content.ComponentName
import android.os.IBinder

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Tasks {
    data class TaskInfo(val taskId: Int, val topPackage: String?, val visible: Boolean)

    private val atm: Any? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "activity_task") as? IBinder
                ?: return@lazy null
            val stub = Class.forName("android.app.IActivityTaskManager\$Stub")
            stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        } catch (t: Throwable) {
            BubbleServer.log("IActivityTaskManager gagal: ${t.message}")
            null
        }
    }

    fun listOnDisplay(displayId: Int): List<TaskInfo> {
        val service = atm ?: run {
            BubbleServer.log("IActivityTaskManager tidak ada")
            return emptyList()
        }
        return try {
            val rawList: List<*>? = try {
                service.javaClass.getMethod("getAllRootTaskInfosOnDisplay", Int::class.javaPrimitiveType)
                    .invoke(service, displayId) as? List<*>
            } catch (_: Throwable) {
                service.javaClass.getMethod("getAllStackInfosOnDisplay", Int::class.javaPrimitiveType)
                    .invoke(service, displayId) as? List<*>
            }
            if (rawList == null) return emptyList()
            rawList.mapNotNull { info ->
                if (info == null) return@mapNotNull null
                val cls = info.javaClass
                val id = try {
                    cls.getField("taskId").getInt(info)
                } catch (_: Throwable) {
                    try {
                        cls.getField("stackId").getInt(info)
                    } catch (_: Throwable) {
                        -1
                    }
                }
                if (id < 0) return@mapNotNull null
                val visible = try {
                    cls.getField("visible").getBoolean(info)
                } catch (_: Throwable) {
                    true
                }
                val topAct = try {
                    cls.getField("topActivity").get(info) as? ComponentName
                } catch (_: Throwable) {
                    null
                }
                TaskInfo(id, topAct?.packageName, visible)
            }
        } catch (t: Throwable) {
            BubbleServer.log("daftar tugas gagal: ${t.cause?.message ?: t.message}")
            emptyList()
        }
    }

    fun moveToDisplay(taskId: Int, displayId: Int): Boolean {
        val service = atm
        if (service != null) {
            try {
                service.javaClass.getMethod(
                    "moveRootTaskToDisplay",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ).invoke(service, taskId, displayId)
                BubbleServer.log("pindah tugas $taskId → display $displayId")
                return true
            } catch (_: Throwable) {
            }
        }
        val out = BubbleServer.sh("am", "display", "move-stack", taskId.toString(), displayId.toString())
        val ok = !out.contains("Error", ignoreCase = true) && !out.contains("Exception", ignoreCase = true)
        if (ok) {
            BubbleServer.log("pindah tugas $taskId → display $displayId")
        } else {
            BubbleServer.log("pindah tugas $taskId gagal: $out")
        }
        return ok
    }

    fun removeTask(taskId: Int) {
        val service = atm ?: return
        try {
            service.javaClass.getMethod("removeTask", Int::class.javaPrimitiveType).invoke(service, taskId)
        } catch (t: Throwable) {
            BubbleServer.log("hapus tugas $taskId gagal: ${t.cause?.message ?: t.message}")
        }
    }
}
