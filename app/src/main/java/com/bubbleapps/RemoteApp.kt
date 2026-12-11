package com.bubbleapps

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

class RemoteApp(
    private val token: String,
    val component: String,
    val w: Int,
    val h: Int,
    private val dpi: Int,
    private val launch: Boolean = true,
    private val onDisplay: ((Int) -> Unit)? = null,
    private val onRotation: ((Int) -> Unit)? = null,
    private val onExit: (() -> Unit)? = null,
    private val onKeyboard: ((Boolean) -> Unit)? = null,
    private val onInputDenied: (() -> Unit)? = null,
    private val onState: ((String, Boolean) -> Unit)? = null
) {
    private val main = Handler(Looper.getMainLooper())
    private val sendLock = Any()

    @Volatile
    private var alive = true

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var outStream: OutputStream? = null

    @Volatile
    private var surface: Surface? = null

    @Volatile
    private var decoder: MediaCodec? = null

    @Volatile
    var frames = 0
        private set

    fun start() {
        thread(isDaemon = true, name = "bubble-remote") {
            runLoop()
        }
    }

    fun setSurface(s: Surface?) {
        surface = s
        if (s != null) {
            synchronized(this) {
                reconfigureDecoderIfNeeded()
            }
        }
    }

    private fun runLoop() {
        var first = true
        while (alive) {
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress("127.0.0.1", Engine.PORT), 2000)
                sock.tcpNoDelay = true
                socket = sock
                outStream = sock.getOutputStream()

                val launchFlag = if (first && launch) "" else " nolaunch"
                first = false
                sendRaw("$token OPEN $w $h $dpi $component$launchFlag\n")
                notifyState(if (launch) "berjalan di layar" else "tersambung lagi di layar", true)

                val dis = DataInputStream(BufferedInputStream(sock.getInputStream()))
                while (alive) {
                    val len = dis.readInt()
                    when (len) {
                        -1 -> {
                            val rot = dis.readInt()
                            main.post { onRotation?.invoke(rot) }
                        }
                        -2 -> {
                            alive = false
                            main.post { onExit?.invoke() }
                            break
                        }
                        -3 -> {
                            val show = dis.readInt() == 1
                            main.post { onKeyboard?.invoke(show) }
                        }
                        -4 -> {
                            main.post { onInputDenied?.invoke() }
                        }
                        else -> {
                            if (len <= 0 || len > 16 * 1024 * 1024) {
                                Log.w("BubbleApps", "paket rusak $len")
                                break
                            }
                            val data = ByteArray(len)
                            dis.readFully(data)
                            decodeFrame(data)
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!alive) break
                Log.w("BubbleApps", "remote $component putus: ${t.message}")
            } finally {
                closeSocketOnly()
                releaseDecoder()
            }
            if (!alive) break
            if (Engine.ping(token) <= 0) {
                notifyState("Mesin aplikasi asli mati — buka GlassFloat untuk menyalakannya", false)
                break
            }
            notifyState("menyambung ulang", false)
            Thread.sleep(700)
        }
    }

    @Synchronized
    private fun reconfigureDecoderIfNeeded() {
        val s = surface ?: return
        if (decoder != null) return
        runCatching {
            val dec = MediaCodec.createDecoderByType("video/avc")
            val fmt = MediaFormat.createVideoFormat("video/avc", w, h)
            dec.configure(fmt, s, null, 0)
            dec.start()
            decoder = dec
        }.onFailure {
            Log.w("BubbleApps", "remote decoder init: ${it.message}")
        }
    }

    @Synchronized
    private fun decodeFrame(data: ByteArray) {
        val s = surface ?: return
        if (decoder == null) {
            reconfigureDecoderIfNeeded()
        }
        val dec = decoder ?: return
        try {
            val inIdx = dec.dequeueInputBuffer(10_000L)
            if (inIdx >= 0) {
                val buf = dec.getInputBuffer(inIdx)
                buf?.clear()
                buf?.put(data)
                dec.queueInputBuffer(inIdx, 0, data.size, System.nanoTime() / 1000L, 0)
            }
            val info = MediaCodec.BufferInfo()
            var outIdx = dec.dequeueOutputBuffer(info, 0L)
            while (outIdx >= 0) {
                dec.releaseOutputBuffer(outIdx, s.isValid)
                frames++
                outIdx = dec.dequeueOutputBuffer(info, 0L)
            }
        } catch (t: Throwable) {
            Log.w("BubbleApps", "remote decode: ${t.message}")
            releaseDecoder()
        }
    }

    @Synchronized
    private fun releaseDecoder() {
        runCatching {
            decoder?.stop()
            decoder?.release()
        }
        decoder = null
    }

    fun down(x: Float, y: Float) = send("D ${x.toInt()} ${y.toInt()}")
    fun move(x: Float, y: Float) = send("M ${x.toInt()} ${y.toInt()}")
    fun up(x: Float, y: Float) = send("U ${x.toInt()} ${y.toInt()}")
    fun cancel() = send("C")
    fun back() = send("BACK")
    fun delete() = send("DEL")
    fun enter() = send("ENTER")
    fun wake() = send("WAKE")
    fun sleep() = send("SLEEP")
    fun launchDefault() = send("LAUNCH")
    fun focusAt(x: Int, y: Int) = send("FOCUS $x $y")
    fun text(value: String) = send("TEXT ${Engine.encodeB64(value)}")

    fun close() {
        alive = false
        closeSocketOnly()
        releaseDecoder()
    }

    private fun send(cmd: String) {
        if (!alive) return
        thread(isDaemon = true) {
            runCatching { sendRaw("$cmd\n") }
                .onFailure { Log.w("BubbleApps", "kirim gagal: ${it.message}") }
        }
    }

    private fun sendRaw(msg: String) {
        synchronized(sendLock) {
            val os = outStream ?: return
            os.write(msg.toByteArray(StandardCharsets.UTF_8))
            os.flush()
        }
    }

    private fun closeSocketOnly() {
        runCatching { socket?.close() }
        socket = null
        outStream = null
    }

    private fun notifyState(msg: String, ready: Boolean) {
        main.post { onState?.invoke(msg, ready) }
    }
}
