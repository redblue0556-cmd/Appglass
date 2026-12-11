package com.bubbleapps.server

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

object BubbleServer {
    const val VERSION = 16
    private const val ROTATED = -1
    private const val EXITED = -2
    private const val KEYBOARD = -3
    private const val INPUT_DENIED = -4

    private val DIALOG_PKGS = setOf(
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )
    private val PKG_RE = Regex("^[A-Za-z0-9_.]+$")
    private val B64_RE = Regex("^[A-Za-z0-9_-]+=*$")
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var logFile = File("/data/local/tmp/bubbleserver.log")

    @Volatile
    var noOwnGroup = false

    @JvmStatic
    fun main(args: Array<String>) {
        val port = args.getOrNull(0)?.toIntOrNull() ?: 27184
        val token = args.getOrNull(1).orEmpty()
        if (token.isEmpty()) {
            log("token kosong")
            return
        }
        if (port != 27184) {
            logFile = File("/data/local/tmp/bubbleserver-$port.log")
        }
        @Suppress("DEPRECATION")
        if (Looper.myLooper() == null) Looper.prepareMainLooper()

        val sysCtx = Sys.systemContext()
        val ctx = if (sysCtx != null) ShellContext(sysCtx) else null
        if (ctx == null) {
            log("context gagal: null")
            return
        }

        log("start v$VERSION port=$port sdk=${Build.VERSION.SDK_INT}")
        val server = try {
            ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
        } catch (t: Throwable) {
            log("port $port terpakai: ${t.message}")
            return
        }

        while (true) {
            val socket = try {
                server.accept()
            } catch (t: Throwable) {
                log("accept: ${t.message}")
                break
            }
            thread(isDaemon = true, name = "bubble-client") {
                try {
                    handle(ctx, socket, token)
                } catch (t: Throwable) {
                    log("client: ${t.message}")
                    runCatching { socket.close() }
                }
            }
        }
    }

    private fun handle(ctx: Context, socket: Socket, token: String) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val line = reader.readLine() ?: run {
            socket.close()
            return
        }
        val parts = line.split(' ')
        if (parts.firstOrNull() != token) {
            log("token salah")
            socket.close()
            return
        }
        val cmd = parts.getOrNull(1) ?: ""
        when (cmd) {
            "PING" -> {
                reply(socket, "PONG $VERSION\n")
                socket.close()
            }
            "QUIT" -> {
                log("quit")
                reply(socket, "OK\n")
                socket.close()
                System.exit(0)
            }
            "LOG" -> {
                val text = runCatching {
                    if (logFile.exists()) logFile.readLines().takeLast(80).joinToString("\n") else ""
                }.getOrDefault("")
                reply(socket, "OK ${b64(text)}\n")
                socket.close()
            }
            "RELISTEN" -> {
                val listener = parts.getOrNull(2) ?: "com.bubbleapps/com.bubbleapps.NotifListener"
                sh("cmd", "notification", "disallow_listener", listener)
                sh("cmd", "notification", "allow_listener", listener)
                log("pendengar notifikasi disambung ulang")
                reply(socket, "OK\n")
                socket.close()
            }
            "CHANS" -> {
                val pkg = parts.getOrNull(2).orEmpty()
                if (!PKG_RE.matches(pkg)) {
                    reply(socket, "ERR paket\n")
                    socket.close()
                    return
                }
                val uid = runCatching { ctx.packageManager.getPackageUid(pkg, 0) }.getOrDefault(-1)
                if (uid < 0) {
                    reply(socket, "ERR tidak ada\n")
                    socket.close()
                    return
                }
                val chans = Channels.list(pkg, uid)
                val encoded = chans.joinToString("\t") { ch ->
                    val name = ch.name?.toString().orEmpty()
                    "${b64(ch.id)}:${ch.importance}:${b64(name)}"
                }
                reply(socket, "OK $encoded\n")
                socket.close()
            }
            "CHANIMP" -> {
                val pkg = parts.getOrNull(2).orEmpty()
                val chanB64 = parts.getOrNull(3).orEmpty()
                val imp = parts.getOrNull(4)?.toIntOrNull()
                if (!PKG_RE.matches(pkg) || !B64_RE.matches(chanB64) || imp == null) {
                    reply(socket, "ERR argumen\n")
                    socket.close()
                    return
                }
                val uid = runCatching { ctx.packageManager.getPackageUid(pkg, 0) }.getOrDefault(-1)
                if (uid < 0) {
                    reply(socket, "ERR tidak ada\n")
                    socket.close()
                    return
                }
                val chId = String(Base64.decode(chanB64, Base64.URL_SAFE or Base64.NO_WRAP), StandardCharsets.UTF_8)
                val ok = Channels.setImportance(pkg, uid, chId, imp)
                log("saluran $pkg/$chId → $imp ($ok)")
                reply(socket, if (ok) "OK\n" else "ERR gagal\n")
                socket.close()
            }
            "OPEN" -> {
                val w = parts.getOrNull(2)?.toIntOrNull() ?: 720
                val h = parts.getOrNull(3)?.toIntOrNull() ?: 1280
                val dpi = parts.getOrNull(4)?.toIntOrNull() ?: 320
                val comp = parts.getOrNull(5).orEmpty()
                val nolaunch = parts.getOrNull(6) == "nolaunch"
                Session(ctx, socket, reader, w, h, dpi, comp, !nolaunch).run()
            }
            else -> {
                reply(socket, "ERR cmd\n")
                socket.close()
            }
        }
    }

    private fun reply(socket: Socket, msg: String) {
        runCatching {
            val os = socket.getOutputStream()
            os.write(msg.toByteArray(StandardCharsets.UTF_8))
            os.flush()
        }
    }

    private fun b64(s: String): String =
        Base64.encodeToString(s.toByteArray(StandardCharsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)

    fun sh(vararg cmd: String): String {
        return try {
            val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out.trim()
        } catch (t: Throwable) {
            "gagal: ${t.message}"
        }
    }

    @Synchronized
    fun log(msg: String) {
        val line = "${fmt.format(Date())} $msg"
        runCatching {
            logFile.appendText(line + "\n")
            val lines = logFile.readLines()
            if (lines.size > 400) {
                logFile.writeText(lines.takeLast(250).joinToString("\n") + "\n")
            }
        }
    }

    class Session(
        private val ctx: Context,
        private val s: Socket,
        private val reader: BufferedReader,
        private val w: Int,
        private val h: Int,
        private val dpi: Int,
        private val comp: String,
        private val launchApp: Boolean = true
    ) {
        @Volatile
        var alive = true

        @Volatile
        var displayId = -1

        private var vdisplay: VirtualDisplay? = null
        private var encoderSurface: Surface? = null
        private var wakeLock: IBinder? = null
        private var downTime = 0L
        private var ownGroup = true
        private var phoneOn = true
        private var screenOn = true
        private var deniedSent = false
        private var lastBack = 0L
        private var kbCheckSeq = 0
        private var kbRequest = false
        private var tiltedNow = false
        private val keyMap: KeyCharacterMap by lazy {
            KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
        }
        private val outLock = Any()
        private var out: DataOutputStream? = null

        @SuppressLint("WrongConstant")
        private fun createDisplay(surface: Surface): VirtualDisplay? {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            // PUBLIC | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | TRUSTED | OWN_DISPLAY_GROUP
            val baseFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                (1 shl 10) or // VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH
                (1 shl 9)     // VIRTUAL_DISPLAY_FLAG_TRUSTED
            val ownGroupFlag = 1 shl 11 // VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP

            ownGroup = !noOwnGroup
            val flags = if (ownGroup) baseFlags or ownGroupFlag else baseFlags
            return try {
                dm.createVirtualDisplay("bubble-app", w, h, dpi, surface, flags)
            } catch (t: Throwable) {
                if (ownGroup) {
                    noOwnGroup = true
                    ownGroup = false
                    log("flags layar dibuang: BUBBLE_VD_DROP (layar baru tanpa grup layar sendiri)")
                    try {
                        dm.createVirtualDisplay("bubble-app", w, h, dpi, surface, baseFlags)
                    } catch (t2: Throwable) {
                        log("createVirtualDisplay gagal: ${t2.message}")
                        null
                    }
                } else {
                    log("createVirtualDisplay gagal: ${t.message}")
                    null
                }
            }
        }

        private fun keepAwake() {
            if (displayId <= 0 || wakeLock != null) return
            wakeLock = Power.acquireWakeLock(displayId)
        }

        private fun setScreen(on: Boolean) {
            screenOn = on
            val vd = vdisplay ?: return
            try {
                vd.javaClass.getMethod("setDisplayState", Boolean::class.javaPrimitiveType)
                    .invoke(vd, on)
                log("layar $displayId ${if (on) "nyala" else "mati"} (setDisplayState=$on)")
            } catch (_: Throwable) {
            }
            if (!on) {
                Power.releaseWakeLock(wakeLock)
                wakeLock = null
                log("display $displayId: wake lock dilepas")
            } else {
                keepAwake()
            }
        }

        private fun launch() {
            if (displayId <= 0 || comp.isEmpty()) return
            log("am start: $comp display=$displayId")
            val res = sh("am", "start", "--display", displayId.toString(), "-n", comp, "-f", "0x18800000")
            if (res.contains("Error", ignoreCase = true) || res.contains("Exception", ignoreCase = true)) {
                log("am start gagal: $res")
            }
        }

        fun run() {
            out = DataOutputStream(s.getOutputStream())
            val fmt = MediaFormat.createVideoFormat("video/avc", w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            }
            val encoder = MediaCodec.createEncoderByType("video/avc")
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = encoder.createInputSurface()
            encoderSurface = surface
            encoder.start()

            val vd = createDisplay(surface)
            if (vd == null) {
                alive = false
                runCatching { encoder.stop(); encoder.release(); surface.release(); s.close() }
                return
            }
            vdisplay = vd
            displayId = vd.display.displayId
            log("display $displayId ${w}x$h dpi=$dpi untuk $comp")
            keepAwake()

            if (launchApp) {
                launch()
            }

            // Input command reader thread
            thread(isDaemon = true, name = "bubble-ctrl") {
                try {
                    while (alive) {
                        val cmdLine = reader.readLine() ?: break
                        handleCtrl(cmdLine)
                    }
                } catch (_: Throwable) {
                } finally {
                    alive = false
                }
            }

            // Watchdog / rotation / dialog / exit monitor thread
            thread(isDaemon = true, name = "bubble-watch") {
                var lastRot = -1
                var hadTask = false
                val startMs = SystemClock.uptimeMillis()
                var sentFrames = 0
                val movedDialogs = mutableMapOf<Int, Int>() // taskId -> originalDisplay
                while (alive) {
                    SystemClock.sleep(300)
                    if (!alive) break
                    val rot = Rotation.getRotation(displayId)
                    if (rot != lastRot) {
                        if (lastRot != -1) {
                            log("display $displayId berputar → $rot")
                            sendCtrlPacket(ROTATED, rot)
                        }
                        lastRot = rot
                    }
                    if (!launchApp) continue
                    val tasks = Tasks.listOnDisplay(displayId)
                    if (tasks.isNotEmpty()) hadTask = true
                    for (t in tasks) {
                        if (t.topPackage != null && DIALOG_PKGS.contains(t.topPackage) && !movedDialogs.containsKey(t.taskId)) {
                            log("dialog ${t.topPackage} di display $displayId → layar utama (tugas ${t.taskId})")
                            if (Tasks.moveToDisplay(t.taskId, 0)) {
                                movedDialogs[t.taskId] = displayId
                            }
                        }
                    }
                    if (movedDialogs.isNotEmpty()) {
                        val mainTasks = Tasks.listOnDisplay(0)
                        val iter = movedDialogs.iterator()
                        while (iter.hasNext()) {
                            val entry = iter.next()
                            val mainTask = mainTasks.firstOrNull { it.taskId == entry.key }
                            if (mainTask == null) {
                                log("tugas ${entry.key} tidak di layar utama lagi")
                                iter.remove()
                            } else if (mainTask.topPackage != null && !DIALOG_PKGS.contains(mainTask.topPackage)) {
                                log("dialog dijawab → tugas ${entry.key} kembali ke display ${entry.value}")
                                Tasks.moveToDisplay(entry.key, entry.value)
                                iter.remove()
                            }
                        }
                    }
                    if (hadTask && tasks.isEmpty() && movedDialogs.isEmpty()) {
                        val elapsed = SystemClock.uptimeMillis() - startMs
                        if (elapsed > 2000L && SystemClock.uptimeMillis() - lastBack < 3000L) {
                            log("display $displayId kosong (aplikasinya keluar), sisa tugas 0")
                            sendCtrlPacket(EXITED, null)
                            alive = false
                            break
                        }
                    }
                }
            }

            // Encode & stream H.264 frames
            val info = MediaCodec.BufferInfo()
            var frameCount = 0
            val startAt = SystemClock.uptimeMillis()
            var retriedNoGroup = false
            try {
                while (alive) {
                    val outIdx = encoder.dequeueOutputBuffer(info, 100_000L)
                    if (outIdx >= 0) {
                        val buf = encoder.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0) {
                            val bytes = ByteArray(info.size)
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.get(bytes)
                            sendFrame(bytes)
                            if (System.getenv("BUBBLE_TEST_NOFRAMES") != "1") {
                                frameCount++
                            }
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                    }
                    if (frameCount == 0 && !retriedNoGroup && ownGroup &&
                        SystemClock.uptimeMillis() - startAt > 3000L
                    ) {
                        retriedNoGroup = true
                        noOwnGroup = true
                        log("display $displayId: 3 dtk tanpa gambar → ulang tanpa grup layar sendiri")
                    }
                }
            } catch (t: Throwable) {
                log("stream $displayId selesai: ${t.message}")
            } finally {
                alive = false
                Power.releaseWakeLock(wakeLock)
                wakeLock = null
                Tasks.listOnDisplay(displayId).forEach { Tasks.removeTask(it.taskId) }
                runCatching { vd.release() }
                runCatching { encoder.stop(); encoder.release() }
                runCatching { surface.release() }
                runCatching { s.close() }
                log("display $displayId dihapus")
            }
        }

        private fun handleCtrl(line: String) {
            val p = line.split(' ')
            when (p[0]) {
                "D" -> {
                    val x = p.getOrNull(1)?.toFloatOrNull() ?: return
                    val y = p.getOrNull(2)?.toFloatOrNull() ?: return
                    touch(MotionEvent.ACTION_DOWN, x, y)
                }
                "M" -> {
                    val x = p.getOrNull(1)?.toFloatOrNull() ?: return
                    val y = p.getOrNull(2)?.toFloatOrNull() ?: return
                    touch(MotionEvent.ACTION_MOVE, x, y)
                }
                "U" -> {
                    val x = p.getOrNull(1)?.toFloatOrNull() ?: return
                    val y = p.getOrNull(2)?.toFloatOrNull() ?: return
                    touch(MotionEvent.ACTION_UP, x, y)
                    checkKeyboardSoon()
                }
                "C" -> {
                    touch(MotionEvent.ACTION_CANCEL, 0f, 0f)
                }
                "BACK" -> {
                    lastBack = SystemClock.uptimeMillis()
                    key(KeyEvent.KEYCODE_BACK)
                }
                "DEL" -> key(KeyEvent.KEYCODE_DEL)
                "ENTER" -> key(KeyEvent.KEYCODE_ENTER)
                "WAKE" -> setScreen(true)
                "SLEEP" -> setScreen(false)
                "LAUNCH" -> launch()
                "FOCUS" -> {
                    val x = p.getOrNull(1)?.toFloatOrNull() ?: return
                    val y = p.getOrNull(2)?.toFloatOrNull() ?: return
                    touch(MotionEvent.ACTION_DOWN, x, y)
                    touch(MotionEvent.ACTION_UP, x, y)
                }
                "TEXT" -> {
                    val b64 = p.getOrNull(1) ?: return
                    val text = String(Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP), StandardCharsets.UTF_8)
                    type(text)
                }
                else -> log("kendali '${p[0]}': tidak dikenal")
            }
        }

        private fun touch(action: Int, x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) {
                downTime = now
            }
            val ev = MotionEvent.obtain(downTime, now, action, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            val ok = Input.inject(ev, displayId)
            ev.recycle()
            if (!ok && !deniedSent) {
                deniedSent = true
                log("display $displayId: sentuhan ditolak sistem HP → kabari klien")
                sendCtrlPacket(INPUT_DENIED, null)
            }
        }

        private fun key(code: Int, meta: Int = 0) {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta)
            down.source = InputDevice.SOURCE_KEYBOARD
            Input.inject(down, displayId)
            val up = KeyEvent(now, now + 10, KeyEvent.ACTION_UP, code, 0, meta)
            up.source = InputDevice.SOURCE_KEYBOARD
            Input.inject(up, displayId)
        }

        private fun type(text: String) {
            val asciiBuf = StringBuilder()
            fun flush() {
                if (asciiBuf.isEmpty()) return
                val events = keyMap.getEvents(asciiBuf.toString().toCharArray())
                if (events != null) {
                    for (ev in events) {
                        Input.inject(ev, displayId)
                    }
                }
                asciiBuf.clear()
            }

            for (ch in text) {
                if (ch.code in 32..126) {
                    asciiBuf.append(ch)
                } else {
                    val normalized = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                        .replace(Regex("\\p{M}+"), "")
                    if (normalized.length == 1 && normalized[0].code in 32..126) {
                        asciiBuf.append(normalized[0])
                    } else {
                        flush()
                        val prev = Clip.getPrimaryText()
                        if (Clip.setPrimaryText(ch.toString())) {
                            key(KeyEvent.KEYCODE_PASTE)
                            SystemClock.sleep(60)
                            if (prev != null) Clip.setPrimaryText(prev)
                        }
                    }
                }
            }
            flush()
        }

        private fun checkKeyboardSoon() {
            val seq = ++kbCheckSeq
            thread(isDaemon = true, name = "bubble-kb") {
                SystemClock.sleep(350)
                if (!alive || seq != kbCheckSeq) return@thread
                val rot = Rotation.getRotation(0)
                val tilted = rot == 1 || rot == 3
                if (tilted != tiltedNow) {
                    tiltedNow = tilted
                    Ime.setDisplayImePolicy(displayId, if (tilted) 2 else 0)
                }
                val shown = Ime.isKeyboardShownForDisplay(displayId)
                if (tilted && shown) {
                    log("display $displayId: kolom ketik diketuk (HP miring) → kolom ketik Bubble Apps")
                    sendCtrlPacket(KEYBOARD, 1)
                } else if (!shown && kbRequest) {
                    kbRequest = false
                    sendCtrlPacket(KEYBOARD, 0)
                }
                if (tilted && shown) kbRequest = true
            }
        }

        private fun sendFrame(bytes: ByteArray) {
            synchronized(outLock) {
                val dos = out ?: return
                dos.writeInt(bytes.size)
                dos.write(bytes)
                dos.flush()
            }
        }

        private fun sendCtrlPacket(code: Int, arg: Int?) {
            synchronized(outLock) {
                runCatching {
                    val dos = out ?: return
                    dos.writeInt(code)
                    if (arg != null) dos.writeInt(arg)
                    dos.flush()
                }
            }
        }
    }
}
