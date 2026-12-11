package com.diag.logger

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File

object L {
    lateinit var dir: File
    private val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US)
    @Synchronized fun w(tag: String, msg: String) {
        try {
            val file = File(dir, "diag.log")
            if (file.length() > 5_000_000) file.renameTo(File(dir, "diag.old.log"))
            file.appendText("${f.format(java.util.Date())} | $tag | $msg\n")
        } catch (_: Exception) {}
    }
}

class MainActivity : Activity() {
    private lateinit var tv: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.dir = File(getExternalFilesDir(null), "logs").apply { mkdirs() }
        val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) { p += Manifest.permission.NEARBY_WIFI_DEVICES; p += Manifest.permission.POST_NOTIFICATIONS }
        if (Build.VERSION.SDK_INT >= 31) p += Manifest.permission.BLUETOOTH_CONNECT
        requestPermissions(p.toTypedArray(), 1)

        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a(); refresh() } }
        tv = TextView(this).apply { textSize = 9f; typeface = Typeface.MONOSPACE }
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16)
            addView(btn("INICIAR GRAVACAO") { startForegroundService(Intent(this@MainActivity, LogService::class.java)) })
            addView(btn("PARAR") { stopService(Intent(this@MainActivity, LogService::class.java)) })
            addView(btn("MARCAR QUEDA AGORA") { L.w("MARK", "queda percebida pelo usuario") })
            addView(btn("IGNORAR ECONOMIA DE BATERIA") {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            })
            addView(btn("COMPARTILHAR LOGS") {
                val uris = ArrayList(L.dir.listFiles()!!.map { FileProvider.getUriForFile(this@MainActivity, "$packageName.fp", it) })
                val i = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(i, "Enviar logs"))
            })
            addView(btn("APAGAR LOGS") { L.dir.listFiles()?.forEach { it.delete() } })
            addView(ScrollView(this@MainActivity).apply { addView(tv) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(ll)
    }

    private fun refresh() {
        tv.text = try { File(L.dir, "diag.log").readLines().takeLast(30).joinToString("\n") } catch (e: Exception) { "sem log" }
    }

    override fun onResume() { super.onResume(); refresh() }
}
