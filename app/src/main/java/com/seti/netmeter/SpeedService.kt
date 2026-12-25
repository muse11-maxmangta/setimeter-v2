package com.seti.netmeter

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*

class SpeedService : Service() {
    companion object { var running = false }

    private val handler = Handler(Looper.getMainLooper())
    private var meter = Meter()
    private lateinit var nm: NotificationManager

    private val tick = object : Runnable {
        override fun run() {
            val s = meter.read()
            Store.sample(this@SpeedService, s[0])
            nm.notify(1, build("دانلود ${s[0] / 1024} KB/s  |  آپلود ${s[1] / 1024} KB/s"))
            SpeedWidget.update(this@SpeedService, s[0], s[1])
            checkLimit()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("speed", "سرعت لحظه‌ای", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alert", "هشدار مصرف", NotificationManager.IMPORTANCE_HIGH))
        val n = build("در حال اندازه‌گیری…")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        running = true
        meter = Meter()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1000)
        return START_STICKY
    }

    private fun build(text: String, channel: String = "speed"): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_gauge)
            .setContentTitle("SetiMeter")
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun checkLimit() {
        val p = Store.prefs(this)
        val limit = p.getLong("limit", 0L)
        val day = p.getString("day", "")
        if (limit > 0 && p.getLong("down", 0L) + p.getLong("up", 0L) > limit && p.getString("warned", "") != day) {
            p.edit().putString("warned", day).apply()
            nm.notify(2, build("مصرف امروز از ${size(limit)} بیشتر شد", "alert"))
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        SpeedWidget.update(this, 0L, 0L)
        super.onDestroy()
    }
}
