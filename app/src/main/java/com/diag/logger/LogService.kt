package com.diag.logger

import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.*
import android.net.wifi.WifiManager
import android.os.*
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Suppress("DEPRECATION")
class LogService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WifiManager
    private lateinit var am: ActivityManager
    private lateinit var pm: PowerManager
    private lateinit var cm: ConnectivityManager
    private var wl: PowerManager.WakeLock? = null
    private var lastDump = 0L
    private var aaType = -1
    private var prevCpu: LongArray? = null
    private lateinit var car: androidx.lifecycle.LiveData<Int>

    private val aaObs = Observer<Int> { t ->
        L.w("EVT", "ANDROID_AUTO " + when (t) { 0 -> "NAO_CONECTADO"; 1 -> "NATIVO"; 2 -> "PROJECAO"; else -> "$t" })
        if (aaType == 2 && t != 2) dump("aa_caiu")
        aaType = t
    }

    private val nc = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { L.w("EVT", "WIFI_NET onAvailable $n") }
        override fun onLost(n: Network) { L.w("EVT", "WIFI_NET onLost $n"); dump("wifi_lost") }
    }

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val a = i.action ?: return
            val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
                i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            val nm = try { d?.name } catch (_: SecurityException) { "?" }
            val ex = i.extras?.keySet()?.joinToString(" ") { k -> "$k=${i.extras?.get(k)}" } ?: ""
            L.w("EVT", "${a.substringAfterLast('.')} dev=$nm ${d?.address ?: ""} $ex")
            if (a == BluetoothDevice.ACTION_ACL_DISCONNECTED) dump("bt_acl_desc")
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        L.dir = File(getExternalFilesDir(null), "logs").apply { mkdirs() }
        val ch = NotificationChannel("d", "Diag", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        val n = Notification.Builder(this, "d").setContentTitle("DiagLogger gravando")
            .setSmallIcon(android.R.drawable.ic_menu_info_details).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)

        wm = applicationContext.getSystemService(WifiManager::class.java)
        am = getSystemService(ActivityManager::class.java)
        pm = getSystemService(PowerManager::class.java)
        cm = getSystemService(ConnectivityManager::class.java)
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "diag:wl").apply { acquire() }

        val f = IntentFilter().apply {
            listOf(
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECT_REQUESTED, BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothAdapter.ACTION_STATE_CHANGED,
                "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED",
                "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED",
                WifiManager.WIFI_STATE_CHANGED_ACTION, WifiManager.NETWORK_STATE_CHANGED_ACTION,
                WifiManager.SUPPLICANT_STATE_CHANGED_ACTION,
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,
                Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF
            ).forEach { addAction(it) }
        }
        registerReceiver(rx, f, Context.RECEIVER_EXPORTED)
        cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), nc)
        car = CarConnection(this).type
        car.observeForever(aaObs)
        L.w("EVT", "SERVICO_INICIADO ${Build.MODEL} Android ${Build.VERSION.RELEASE} SDK ${Build.VERSION.SDK_INT}")
        h.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() { try { snap() } catch (e: Exception) { L.w("ERR", "snap ${e.message}") }; h.postDelayed(this, 5000) }
    }

    private fun snap() {
        val w = try {
            wm.connectionInfo.let {
                val band = if (it.frequency in 2400..2500) "2.4G" else if (it.frequency in 4900..5900) "5G" else "?"
                "ssid=${it.ssid} bssid=${it.bssid} rssi=${it.rssi} link=${it.linkSpeed} tx=${it.txLinkSpeedMbps} rx=${it.rxLinkSpeedMbps} freq=${it.frequency}($band) std=${it.wifiStandard} supp=${it.supplicantState}"
            }
        } catch (e: Exception) { "err ${e.message}" }
        val bt = try { getSystemService(BluetoothManager::class.java).adapter?.isEnabled } catch (_: Exception) { null }
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        L.w("SNAP", "wifi[$w] bt=$bt aa=$aaType ram=${mi.availMem shr 20}/${mi.totalMem shr 20}MB low=${mi.lowMemory} cpu=${cpu()} " +
            "bat=${b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)}% ${temp}C plug=${b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)} " +
            "therm=${pm.currentThermalStatus} psave=${pm.isPowerSaveMode} idle=${pm.isDeviceIdleMode} screen=${pm.isInteractive}")
    }

    private fun cpu(): String = try {
        val p = File("/proc/stat").bufferedReader().use { it.readLine() }.split(" ").filter { it.isNotEmpty() }.drop(1).map { it.toLong() }
        val idle = p[3] + p[4]; val tot = p.sum()
        val pv = prevCpu; prevCpu = longArrayOf(idle, tot)
        if (pv == null) "0%" else "%.0f%%".format(100.0 * (1 - (idle - pv[0]).toDouble() / (tot - pv[1])))
    } catch (_: Exception) { "n/d" }

    private fun dump(why: String) {
        val now = System.currentTimeMillis()
        if (now - lastDump < 20000) return
        lastDump = now
        Thread {
            try {
                Thread.sleep(2500)
                val out = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "6000", "-v", "threadtime")).inputStream.bufferedReader().readLines()
                val re = Regex("(?i)wifi|wlan|wpa_|supplicant|bluetooth|bt_|bta_|btm_|gearhead|projection|CAR\\.|deauth|disassoc|CTRL-EVENT|reason|netd|connectivity")
                val sel = out.filter { re.containsMatchIn(it) }.takeLast(400)
                if (sel.isEmpty()) L.w("EVT", "dump vazio ($why): READ_LOGS nao concedido?")
                else {
                    File(L.dir, "dump_${SimpleDateFormat("MMdd_HHmmss", Locale.US).format(Date())}_$why.txt").writeText(sel.joinToString("\n"))
                    L.w("EVT", "dump salvo ($why) ${sel.size} linhas")
                }
                L.dir.listFiles { f -> f.name.startsWith("dump_") }?.sortedBy { it.name }?.dropLast(30)?.forEach { it.delete() }
            } catch (e: Exception) { L.w("ERR", "dump ${e.message}") }
        }.start()
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { unregisterReceiver(rx); cm.unregisterNetworkCallback(nc); car.removeObserver(aaObs) } catch (_: Exception) {}
        wl?.release()
        L.w("EVT", "SERVICO_PARADO")
        super.onDestroy()
    }
}
