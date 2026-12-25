package com.seti.netmeter

import android.content.Context
import android.net.TrafficStats
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun rxTotal() = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
fun txTotal() = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)

fun size(b: Long): String =
    if (b >= 1L shl 30) String.format(Locale.US, "%.2f GB", b / 1073741824.0)
    else String.format(Locale.US, "%.1f MB", b / 1048576.0)

class Meter {
    private var rx = rxTotal()
    private var tx = txTotal()
    private var time = SystemClock.elapsedRealtime()

    fun read(): LongArray {
        val r = rxTotal()
        val t = txTotal()
        val now = SystemClock.elapsedRealtime()
        val ms = (now - time).coerceAtLeast(1L)
        val dr = (r - rx).coerceAtLeast(0L)
        val dt = (t - tx).coerceAtLeast(0L)
        rx = r
        tx = t
        time = now
        return longArrayOf(dr * 1000 / ms, dt * 1000 / ms, dr, dt)
    }
}

object Store {
    fun prefs(c: Context) = c.getSharedPreferences("seti", Context.MODE_PRIVATE)

    @Synchronized
    fun sample(c: Context, speed: Long) {
        val p = prefs(c)
        val e = p.edit()
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val r = rxTotal()
        val t = txTotal()
        val sameDay = p.getString("day", "") == day
        var down = 0L
        var up = 0L
        if (sameDay) {
            val lr = p.getLong("lastRx", r)
            val lt = p.getLong("lastTx", t)
            down = p.getLong("down", 0L) + if (r >= lr) r - lr else r
            up = p.getLong("up", 0L) + if (t >= lt) t - lt else t
        } else {
            for (h in 0..23) e.remove("h$h")
        }
        val key = "h" + Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val old = if (sameDay) p.getFloat(key, 0f) else 0f
        e.putFloat(key, maxOf(old, speed / 1048576f))
        e.putString("day", day).putLong("lastRx", r).putLong("lastTx", t)
        e.putLong("down", down).putLong("up", up).apply()
    }
}
