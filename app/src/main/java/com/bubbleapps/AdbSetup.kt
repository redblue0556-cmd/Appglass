package com.bubbleapps

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class AdbSetup(
    private val activity: Activity,
    private val token: String,
    private val onStatus: (String) -> Unit,
    private val onDone: (Boolean) -> Unit,
    private val onPairingPort: ((Int?) -> Unit)? = null,
    private val onAwaitInput: (() -> Unit)? = null
) {
    private val main = Handler(Looper.getMainLooper())
    private val nsd = activity.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val localAddrs: Set<String> by lazy { collectLocalAddrs() }

    @Volatile
    private var connectPort = -1

    @Volatile
    private var pairingPort = -1

    @Volatile
    private var cancelled = false

    @Volatile
    private var starting = false

    fun start(openDevSettings: Boolean = true) {
        stopDiscovery()
        cancelled = false
        pairingPort = -1
        connectPort = -1
        main.post { onPairingPort?.invoke(null) }
        say(if (openDevSettings) "Menyalakan mesin…" else "Mencari layanan Debug Nirkabel…")

        thread(isDaemon = true, name = "bubble-adb") {
            if (Engine.ping(token) >= Engine.VERSION) {
                finish(true, "Mesin aplikasi asli aktif")
                return@thread
            }

            if (Build.VERSION.SDK_INT < 30) {
                connectPort = 5555
                if (tryConnectAndStart(silent = true)) {
                    return@thread
                }
                connectPort = -1
                finish(
                    ok = false,
                    msg = "Android ${Build.VERSION.RELEASE} belum punya Debug nirkabel bawaan (butuh Android 11+, atau jalankan 'adb tcpip 5555' dari PC). Garis sisi layar & kartu pesan tetap aktif.",
                    notifyFailure = false
                )
                return@thread
            }

            discover("_adb-tls-connect._tcp") { port ->
                connectPort = port
                tryQuickStart()
            }

            // Give mDNS a short moment to find an already-paired connect service
            Thread.sleep(1200)
            if (cancelled) return@thread
            if (connectPort > 0 && tryConnectAndStart()) {
                return@thread
            }

            // Start continuous pairing service discovery
            discover("_adb-tls-pairing._tcp") { port ->
                pairingPort = port
                main.post { onPairingPort?.invoke(port) }
                say("Port pairing terdeteksi ($port) — ketik 6 angka kode lalu ketuk Sambungkan")
            }

            PairingReceiver.onCode = { code ->
                handlePairingCode(code)
            }

            val hasNotifPerm = Build.VERSION.SDK_INT < 33 ||
                activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

            if (openDevSettings) {
                if (!hasNotifPerm) {
                    main.post {
                        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
                    }
                    say("Izinkan notifikasi atau ketik kode 6 angka langsung di panel Setelan")
                    main.post { onAwaitInput?.invoke() }
                    return@thread
                }

                if (postPairNotification("1. Opsi pengembang → Debug nirkabel (nyalakan)\n2. Ketuk \"Sambungkan perangkat dengan kode pairing\"\n3. Masukkan 6 angkanya di panel Setelan (bisa Layar Belah) atau di notifikasi ini")) {
                    say("Buka Debug nirkabel → ketuk Sambungkan dengan kode pairing")
                    main.post {
                        onAwaitInput?.invoke()
                        runCatching {
                            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                        }.onFailure {
                            runCatching { activity.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                        }
                    }
                } else {
                    say("Ketuk Sambungkan dengan kode pairing di Debug nirkabel, lalu ketik 6 angka di Setelan")
                    main.post { onAwaitInput?.invoke() }
                }
            } else {
                if (hasNotifPerm) {
                    postPairNotification("Mode Setelan aktif — ketik 6 angka kode pairing di panel GlassFloat atau langsung di sini")
                }
                say("Siap mendeteksi port pairing — buka Debug nirkabel (pakai Layar Belah agar lebih mudah)")
                main.post { onAwaitInput?.invoke() }
            }
        }
    }

    fun submitCode(rawCode: String, manualPort: Int? = null) {
        cancelled = false
        val hasDiscovery = synchronized(listeners) { listeners.isNotEmpty() }
        if (!hasDiscovery) {
            discover("_adb-tls-connect._tcp") { port ->
                connectPort = port
                tryQuickStart()
            }
            discover("_adb-tls-pairing._tcp") { port ->
                pairingPort = port
                main.post { onPairingPort?.invoke(port) }
            }
            PairingReceiver.onCode = { code ->
                handlePairingCode(code)
            }
        }
        handlePairingCode(rawCode, manualPort)
    }

    fun cancel() {
        cancelled = true
        PairingReceiver.onCode = null
        stopDiscovery()
    }

    private fun tryQuickStart() {
        if (cancelled || starting) return
        synchronized(this) {
            if (starting) return
            starting = true
        }
        thread(isDaemon = true, name = "bubble-adb-wait") {
            try {
                tryConnectAndStart()
            } finally {
                starting = false
            }
        }
    }

    private fun handlePairingCode(rawCode: String, manualPort: Int? = null) {
        val code = rawCode.filter { it.isDigit() }
        if (code.length != 6) {
            say("Kode pairing harus 6 angka (contoh: 123456)")
            main.post { onAwaitInput?.invoke() }
            return
        }

        thread(isDaemon = true, name = "bubble-pair") {
            say("Menyambungkan dengan kode $code…")
            statusNotification("Memeriksa kode pairing…", "Jangan tutup jendela kode pairing dulu", ongoing = true)

            val explicitPort = manualPort?.takeIf { it in 1..65535 }
            if (explicitPort == null && pairingPort <= 0) {
                waitFor(4000L) { pairingPort > 0 }
            }
            val pPort = explicitPort ?: pairingPort
            if (pPort <= 0) {
                val msg = "Port pairing belum terdeteksi — pastikan jendela kode pairing terbuka atau isi angka Port"
                say(msg, true)
                postPairNotification(msg)
                main.post { onAwaitInput?.invoke() }
                return@thread
            }

            val paired = try {
                BubbleAdb.get(activity).pair("127.0.0.1", pPort, code)
            } catch (t: Throwable) {
                Log.w("BubbleApps", "pair", t)
                false
            }
            if (!paired) {
                val msg = "Kode atau port ($pPort) salah / kedaluwarsa — cek kode 6 angka & port terbaru"
                say(msg, true)
                postPairNotification(msg)
                main.post { onAwaitInput?.invoke() }
                return@thread
            }

            statusNotification(
                "Pairing berhasil ✓",
                "Menyalakan mesin GlassFloat…",
                ongoing = true
            )
            say("Pairing berhasil ✓ Menyalakan mesin…")
            waitFor(5000L) { connectPort > 0 }
            if (!tryConnectAndStart()) {
                finish(false, "Pairing berhasil, tapi Debug nirkabel belum tersambung — ketuk Nyalakan Otomatis")
            }
        }
    }

    private fun tryConnectAndStart(silent: Boolean = false): Boolean {
        val port = connectPort
        if (port <= 0) return false
        val adb = BubbleAdb.get(activity)
        val connected = try {
            adb.connect("127.0.0.1", port)
        } catch (t: Throwable) {
            Log.w("BubbleApps", "adb connect", t)
            false
        }
        if (!connected) {
            if (!silent) say("ADB belum diizinkan ($port)")
            return false
        }
        say("ADB tersambung, menyalakan mesin…")
        return startServer(adb)
    }

    private fun startServer(adb: BubbleAdb): Boolean {
        say("Menyalakan mesin… pertama kali setelah update bisa sampai 20 detik, tetap di layar ini")
        val killCmd = "for p in \$(pidof app_process); do grep -q BubbleServer /proc/\$p/cmdline 2>/dev/null && kill \$p; done; sleep 0.4; echo ok"
        shellExec(adb, killCmd)

        val apkPath = activity.applicationInfo.sourceDir
        val launchCmd = "setsid sh -c 'CLASSPATH=$apkPath exec app_process /system/bin com.bubbleapps.server.BubbleServer ${Engine.PORT} $token' </dev/null >/dev/null 2>&1 &"
        runCatching {
            adb.openStream("shell,v2,raw:$launchCmd").use { stream ->
                Log.d("BubbleApps", "adb: server dijalankan (shell v2)")
                Thread.sleep(200)
                stream.close()
            }
        }.onFailure {
            shellExec(adb, launchCmd)
        }

        for (attempt in 1..25) {
            if (cancelled) return false
            if (Engine.ping(token) >= Engine.VERSION) {
                finish(true, "Mesin aplikasi asli aktif")
                return true
            }
            if (attempt == 10) {
                say("Mencoba lagi menyalakan mesin…")
            }
            Thread.sleep(800)
        }

        val tail = shellExec(adb, "tail -n 4 /data/local/tmp/bubbleserver.log 2>/dev/null")
        Log.w("BubbleApps", "mesin belum menjawab: $tail")
        val errMsg = when {
            tail.contains("terpakai") ->
                "Port mesin masih dipakai — matikan lalu nyalakan lagi Debug nirkabel, terus ketuk Nyalakan"
            tail.contains("gagal") ->
                "Mesin gagal menyala: $tail"
            else ->
                "Mesin tidak menjawab — tetap di layar GlassFloat sampai selesai, lalu ketuk Nyalakan lagi"
        }
        finish(false, errMsg)
        return false
    }

    private fun shellExec(adb: BubbleAdb, cmd: String): String {
        return try {
            val stream = adb.openStream("shell:$cmd")
            val sb = StringBuilder()
            val latch = CountDownLatch(1)
            thread(isDaemon = true, name = "bubble-adb-read") {
                try {
                    val buf = ByteArray(1024)
                    val input = stream.openInputStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        sb.append(String(buf, 0, n))
                    }
                } catch (_: Throwable) {
                } finally {
                    latch.countDown()
                }
            }
            latch.await(3, TimeUnit.SECONDS)
            runCatching { stream.close() }
            sb.toString().trim()
        } catch (t: Throwable) {
            Log.w("BubbleApps", "shell: $cmd", t)
            ""
        }
    }

    private fun discover(serviceType: String, onFound: (Int) -> Unit) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val hostAddr = info.host?.hostAddress ?: return
                        if (hostAddr == "127.0.0.1" || localAddrs.contains(hostAddr)) {
                            Log.d("BubbleApps", "nsd ${info.serviceName} port=${info.port}")
                            onFound(info.port)
                        }
                    }
                })
            }
        }
        synchronized(listeners) {
            listeners.add(listener)
        }
        runCatching {
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopDiscovery() {
        synchronized(listeners) {
            for (l in listeners) {
                runCatching { nsd.stopServiceDiscovery(l) }
            }
            listeners.clear()
        }
    }

    private fun collectLocalAddrs(): Set<String> {
        val result = mutableSetOf("127.0.0.1", "::1")
        runCatching {
            for (nif in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (addr in Collections.list(nif.inetAddresses)) {
                    addr.hostAddress?.let { result.add(it) }
                }
            }
        }
        return result
    }

    private fun waitFor(timeoutMs: Long, predicate: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!cancelled && !predicate() && System.currentTimeMillis() < end) {
            Thread.sleep(150)
        }
    }

    private fun ensurePairChannel(): NotificationManager {
        val nm = activity.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel("bubble_pair", "Pairing ADB", NotificationManager.IMPORTANCE_HIGH)
        nm.createNotificationChannel(ch)
        return nm
    }

    private fun postPairNotification(text: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val nm = ensurePairChannel()
        val ri = RemoteInput.Builder("code").setLabel("Kode pairing 6 angka").build()
        val replyIntent = Intent(activity, PairingReceiver::class.java)
        val replyFlags = if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPi = PendingIntent.getBroadcast(
            activity,
            101,
            replyIntent,
            replyFlags
        )
        val action = Notification.Action.Builder(null, "Masukkan kode", replyPi)
            .addRemoteInput(ri)
            .build()

        val notif = Notification.Builder(activity, "bubble_pair")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("GlassFloat: pairing debug nirkabel")
            .setContentText("Opsi developer → Wireless debugging → Sambungkan dengan kode pairing, lalu ketik kodenya di sini")
            .setStyle(Notification.BigTextStyle().bigText(text))
            .addAction(action)
            .setOngoing(true)
            .build()
        nm.notify(NOTIF_ID, notif)
        return true
    }

    private fun statusNotification(title: String, body: String, ongoing: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = ensurePairChannel()
        val openPi = PendingIntent.getActivity(
            activity,
            102,
            Intent(activity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(activity, "bubble_pair")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPi)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    private fun say(msg: String, isErr: Boolean = false) {
        main.post { onStatus(msg) }
    }

    private fun finish(ok: Boolean, msg: String, notifyFailure: Boolean = true) {
        stopDiscovery()
        PairingReceiver.onCode = null
        if (ok) {
            statusNotification("Mesin aktif ✓", "GlassFloat siap dipakai — ketuk untuk membukanya", ongoing = false)
        } else if (notifyFailure) {
            statusNotification("Mesin gagal menyala", msg, ongoing = false)
        }
        main.post {
            onStatus(msg)
            onDone(ok)
        }
    }

    companion object {
        private const val NOTIF_ID = 7711
    }
}
