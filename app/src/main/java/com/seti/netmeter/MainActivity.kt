package com.seti.netmeter

import android.Manifest
import android.app.*
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
import android.telephony.CellInfoLte
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Calendar
import kotlin.math.abs

class MainActivity : Activity() {
    private val cyan = Color.parseColor("#00E5FF")
    private val green = Color.parseColor("#39FF88")
    private val orange = Color.parseColor("#FFA726")
    private val red = Color.parseColor("#FF4D5E")
    private val gray = Color.parseColor("#8FA9BF")
    private val handler = Handler(Looper.getMainLooper())
    private var meter = Meter()
    private var sessionDown = 0L
    private var sessionUp = 0L
    private var seconds = 0
    private var testing = false

    private lateinit var status: TextView
    private lateinit var gauge: GaugeView
    private lateinit var down: TextView
    private lateinit var up: TextView
    private lateinit var ping: TextView
    private lateinit var jitter: TextView
    private lateinit var stability: TextView
    private lateinit var testResult: TextView
    private lateinit var todayDown: TextView
    private lateinit var todayUp: TextView
    private lateinit var session: TextView
    private lateinit var chart: ChartView
    private lateinit var cellText: TextView
    private lateinit var apps: LinearLayout
    private lateinit var ipText: TextView
    private lateinit var serviceButton: TextView
    private val metrics = mutableListOf<Pair<ProgressBar, TextView>>()

    private val tick = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor("#FF102434"), Color.parseColor("#FF060C15"))).apply {
        cornerRadius = dp(18).toFloat()
        setStroke(dp(1), (color and 0x00FFFFFF) or 0x99000000.toInt())
    }

    private fun box(parent: LinearLayout, color: Int = cyan, weight: Float = 0f) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(color)
            elevation = dp(6).toFloat()
            if (Build.VERSION.SDK_INT >= 28) outlineSpotShadowColor = color
            setPadding(dp(10), dp(10), dp(10), dp(10))
            val width = if (weight > 0f) 0 else -1
            parent.addView(this, LinearLayout.LayoutParams(width, -2, weight).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }

    private fun row(parent: LinearLayout) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    private fun label(parent: LinearLayout, s: String, sp: Float = 14f, color: Int = Color.WHITE) =
        TextView(this).apply {
            text = s
            textSize = sp
            setTextColor(color)
            gravity = Gravity.CENTER
            setShadowLayer(12f, 0f, 0f, (color and 0x00FFFFFF) or 0x66000000)
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }

    private fun bar(parent: LinearLayout, color: Int, width: Int = -1, weight: Float = 0f) =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(color)
            parent.addView(this, LinearLayout.LayoutParams(width, dp(14), weight))
        }

    private fun button(parent: LinearLayout, s: String, color: Int, weight: Float = 0f, click: () -> Unit): TextView {
        val holder = box(parent, color, weight)
        holder.setOnClickListener { click() }
        return label(holder, s, 15f, color)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.parseColor("#02050A"))
        }
        val scroll = ScrollView(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        scroll.addView(page)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val head = row(page)
        head.addView(ImageView(this).apply { setImageResource(R.drawable.ic_gauge) }, dp(72), dp(72))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        label(titles, "SetiMeter", 30f)
        label(titles, "نمایش لحظه‌ای سرعت و مصرف اینترنت", 12f, gray)
        status = label(box(page, green), "", 14f, green)

        val main = box(page, green)
        label(main, "سرعت دانلود فعلی", 14f, cyan)
        gauge = GaugeView(this)
        gauge.max = Store.prefs(this).getInt("max", 100).toFloat()
        main.addView(gauge)
        val speeds = row(main)
        down = label(box(speeds, green, 1f), "↓", 18f, green)
        up = label(box(speeds, cyan, 1f), "↑", 18f, cyan)
        val quality = row(main)
        ping = label(box(quality, cyan, 1f), "⏱ پینگ\n—")
        jitter = label(box(quality, cyan, 1f), "〰 جیتر\n—")
        stability = label(box(quality, orange, 1f), "📶 پایداری\n—", 14f, orange)
        testResult = label(main, "", 13f, gray)
        button(main, "⟳ شروع تست سرعت", green) { speedTest() }

        val today = row(page)
        todayDown = label(box(today, green, 1f), "", 17f, green)
        todayUp = label(box(today, cyan, 1f), "", 17f, cyan)
        val chartCard = box(page)
        session = label(chartCard, "", 13f, gray)
        label(chartCard, "نمودار سرعت ساعت‌های امروز", 14f, cyan)
        chart = ChartView(this)
        chartCard.addView(chart, LinearLayout.LayoutParams(-1, dp(110)))

        val signal = box(page)
        label(signal, "📊 وضعیت سیگنال مودم", 17f)
        for (name in listOf("RSRP", "SINR", "RSRQ", "RSSI")) {
            val line = row(signal)
            line.layoutDirection = View.LAYOUT_DIRECTION_LTR
            val value = label(line, "—", 13f)
            value.layoutParams = LinearLayout.LayoutParams(dp(85), -2)
            val progress = bar(line, gray, 0, 1f)
            label(line, name, 12f, gray).layoutParams = LinearLayout.LayoutParams(dp(48), -2)
            metrics.add(progress to value)
        }
        cellText = label(signal, "", 13f, cyan)

        val appCard = box(page)
        label(appCard, "📈 مصرف امروز بر اساس برنامه", 17f)
        apps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appCard.addView(apps)

        val ipCard = box(page, green)
        label(ipCard, "🌐 IP من", 18f, green)
        ipText = label(ipCard, "")
        button(ipCard, "⟳ تازه‌سازی IP", cyan) { loadIp() }

        val controls = row(page)
        serviceButton = button(controls, "", green, 1f) { toggleService() }
        button(controls, "⚙ تنظیمات", cyan, 1f) { settings() }

        val nav = LinearLayout(this).apply { background = shape(cyan) }
        root.addView(nav)
        val items = listOf<Pair<String, () -> Unit>>(
            "🏠\nخانه" to { scroll.smoothScrollTo(0, 0) },
            "📊\nوضعیت" to { scroll.smoothScrollTo(0, signal.top) },
            "🎛\nکنترل" to { scroll.smoothScrollTo(0, controls.top) },
            "🔔\nاعلان" to {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            },
            "⚙\nتنظیمات" to { settings() })
        for ((s, click) in items) {
            val item = label(nav, s, 12f, cyan)
            item.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            item.setPadding(0, dp(8), 0, dp(8))
            item.setOnClickListener { click() }
        }
        setContentView(root)

        val wanted = mutableListOf(Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(wanted.toTypedArray(), 1)
        loadIp()
    }

    override fun onResume() {
        super.onResume()
        meter = Meter()
        handler.post(tick)
        loadApps()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun update() {
        val s = meter.read()
        Store.sample(this, s[0])
        sessionDown += s[2]
        sessionUp += s[3]
        gauge.setSpeed(s[0] / 1048576f)
        down.text = "↓ دانلود\n${s[0] / 1024} KB/s"
        up.text = "↑ آپلود\n${s[1] / 1024} KB/s"
        val p = Store.prefs(this)
        todayDown.text = "↓ دانلود امروز\n${size(p.getLong("down", 0L))}"
        todayUp.text = "↑ آپلود امروز\n${size(p.getLong("up", 0L))}"
        session.text = "این جلسه:  ↓ ${size(sessionDown)}   ↑ ${size(sessionUp)}"
        chart.invalidate()
        serviceButton.text = if (SpeedService.running) "■ توقف اعلان" else "▶ نمایش در اعلان"
        if (seconds++ % 3 == 0) updateSignal()
    }

    @Suppress("MissingPermission", "DEPRECATION")
    private fun updateSignal() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val tm = getSystemService(TelephonyManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val type = when {
            caps == null -> "قطع"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            else -> when (runCatching { tm.dataNetworkType }.getOrDefault(0)) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                else -> "موبایل"
            }
        }
        status.text = (if (caps != null) "● متصل" else "○ قطع") + "  |  ${tm.networkOperatorName} • $type"

        val cell = runCatching { tm.allCellInfo }.getOrNull()
            ?.filterIsInstance<CellInfoLte>()?.firstOrNull { it.isRegistered }
        if (cell == null) {
            cellText.text = "اطلاعات LTE در دسترس نیست (مجوز و موقعیت مکانی را روشن کنید)"
            for ((progress, value) in metrics) {
                progress.progress = 0
                value.text = "—"
            }
            return
        }
        val st = cell.cellSignalStrength
        val rssi = if (Build.VERSION.SDK_INT >= 29) st.rssi else Int.MAX_VALUE
        metric(0, st.rsrp, -130, -70, "dBm")
        metric(1, st.rssnr, -5, 25, "dB")
        metric(2, st.rsrq, -20, -5, "dB")
        metric(3, rssi, -110, -50, "dBm")
        val id = cell.cellIdentity
        val band = if (Build.VERSION.SDK_INT >= 30) id.bands.joinToString { "B$it" } else "—"
        fun show(v: Int) = if (v == Int.MAX_VALUE) "—" else v.toString()
        cellText.text = "CellID ${show(id.ci)}  •  PCI ${show(id.pci)}\nEARFCN ${show(id.earfcn)}  •  Band $band"
    }

    private fun metric(i: Int, v: Int, min: Int, max: Int, unit: String) {
        val (progress, value) = metrics[i]
        if (v == Int.MAX_VALUE) {
            progress.progress = 0
            value.text = "—"
            return
        }
        val percent = ((v - min) * 100 / (max - min)).coerceIn(3, 100)
        val color = if (percent > 65) green else if (percent > 35) orange else red
        progress.progress = percent
        progress.progressTintList = ColorStateList.valueOf(color)
        value.text = "$v $unit"
        value.setTextColor(color)
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        apps.removeAllViews()
        val ops = getSystemService(AppOpsManager::class.java)
        if (ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
            != AppOpsManager.MODE_ALLOWED) {
            button(apps, "اجازه دسترسی به مصرف برنامه‌ها", orange) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            return
        }
        Thread {
            val manager = getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
            }.timeInMillis
            val totals = HashMap<Int, Long>()
            for (net in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
                runCatching {
                    val stats = manager.querySummary(net, null, start, System.currentTimeMillis())
                    val b = NetworkStats.Bucket()
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(b)
                        totals[b.uid] = (totals[b.uid] ?: 0L) + b.rxBytes + b.txBytes
                    }
                    stats.close()
                }
            }
            val top = totals.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
            runOnUiThread {
                apps.removeAllViews()
                val colors = intArrayOf(Color.MAGENTA, cyan, red, green, orange)
                val most = top.firstOrNull()?.second?.coerceAtLeast(1L) ?: 1L
                top.forEachIndexed { i, (uid, bytes) ->
                    val pkg = packageManager.getPackagesForUid(uid)?.firstOrNull()
                    val info = pkg?.let { runCatching { packageManager.getApplicationInfo(it, 0) }.getOrNull() }
                    val name = info?.let { packageManager.getApplicationLabel(it).toString() } ?: "سیستم / سایر"
                    val line = row(apps)
                    val icon = ImageView(this)
                    if (info != null) icon.setImageDrawable(packageManager.getApplicationIcon(info))
                    line.addView(icon, dp(34), dp(34))
                    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    line.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
                    label(column, "$name  •  ${size(bytes)}", 13f)
                    bar(column, colors[i]).progress = (bytes * 100 / most).toInt()
                }
            }
        }.start()
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
    }

    private fun speedTest() {
        if (testing) return
        testing = true
        testResult.text = "در حال تست…"
        Thread {
            try {
                val times = List(5) {
                    val start = SystemClock.elapsedRealtime()
                    Socket().use { it.connect(InetSocketAddress("speed.cloudflare.com", 443), 5000) }
                    SystemClock.elapsedRealtime() - start
                }
                val avg = times.average().toInt()
                val jit = times.zipWithNext { a, b -> abs(a - b) }.average().toInt()
                runOnUiThread {
                    ping.text = "⏱ پینگ\n$avg ms"
                    jitter.text = "〰 جیتر\n$jit ms"
                    stability.text = "📶 پایداری\n" + if (jit < 10) "خوب" else if (jit < 30) "متوسط" else "ضعیف"
                }
                var start = SystemClock.elapsedRealtime()
                var total = 0L
                open("https://speed.cloudflare.com/__down?bytes=5000000").inputStream.use {
                    val buffer = ByteArray(16384)
                    while (true) {
                        val n = it.read(buffer)
                        if (n < 0) break
                        total += n
                    }
                }
                val dl = total * 1000.0 / (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L) / 1048576
                val data = ByteArray(1000000)
                start = SystemClock.elapsedRealtime()
                val c = open("https://speed.cloudflare.com/__up")
                c.doOutput = true
                c.setFixedLengthStreamingMode(data.size)
                c.outputStream.use { it.write(data) }
                check(c.responseCode == 200)
                val ul = data.size * 1000.0 / (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L) / 1048576
                runOnUiThread { testResult.text = "نتیجه (MB/s):  ↓ %.2f   ↑ %.2f".format(dl, ul) }
            } catch (e: Exception) {
                runOnUiThread { testResult.text = "تست ناموفق بود؛ اینترنت را بررسی کنید." }
            }
            testing = false
        }.start()
    }

    private fun loadIp() {
        ipText.text = "در حال دریافت…"
        Thread {
            try {
                val j = JSONObject(open("https://api.ipapi.is/").inputStream.bufferedReader().use { it.readText() })
                val ip = j.getString("ip")
                runOnUiThread { showIp(j, ip) }
            } catch (e: Exception) {
                runOnUiThread {
                    ipText.setTextColor(red)
                    ipText.text = "دریافت IP ناموفق بود. دوباره تلاش کنید."
                }
            }
        }.start()
    }

    private fun showIp(j: JSONObject, ip: String) {
        val cm = getSystemService(ConnectivityManager::class.java)
        val vpn = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val place = j.optJSONObject("location")
        var result = "امتیاز تمیزی: نامشخص"
        var color = Color.WHITE
        if (j.has("is_proxy") && j.has("is_abuser")) {
            var score = 100
            for ((key, value) in mapOf("is_abuser" to 50, "is_tor" to 50, "is_proxy" to 30,
                "is_vpn" to 20, "is_datacenter" to 15)) if (j.optBoolean(key)) score -= value
            score = score.coerceAtLeast(0)
            color = if (score >= 75) green else if (score >= 45) Color.YELLOW else red
            val word = if (score >= 75) "تمیز" else if (score >= 45) "مشکوک" else "کثیف"
            result = "امتیاز تمیزی (تخمینی): $score٪ • $word"
        }
        ipText.setTextColor(color)
        ipText.text = (if (vpn) "🔒 VPN فعال است\n" else "") + "IP: $ip" +
            "\nکشور: ${place?.optString("country") ?: "نامشخص"}" +
            "\nشهر: ${place?.optString("city") ?: "نامشخص"}" +
            "\nISP: ${j.optJSONObject("company")?.optString("name") ?: "نامشخص"}\n$result"
    }

    private fun toggleService() {
        val intent = Intent(this, SpeedService::class.java)
        if (SpeedService.running) {
            stopService(intent)
            SpeedService.running = false
        } else {
            startForegroundService(intent)
        }
    }

    private fun settings() {
        val names = arrayOf("سقف عقربه: ۱۰", "سقف عقربه: ۵۰", "سقف عقربه: ۱۰۰",
            "هشدار مصرف: خاموش", "هشدار مصرف: ۵۰۰ مگابایت", "هشدار مصرف: ۱ گیگابایت",
            "هشدار مصرف: ۵ گیگابایت")
        AlertDialog.Builder(this).setTitle("تنظیمات").setItems(names) { _, i ->
            val e = Store.prefs(this).edit()
            if (i < 3) {
                val max = intArrayOf(10, 50, 100)[i]
                gauge.max = max.toFloat()
                e.putInt("max", max)
            } else {
                e.putLong("limit", longArrayOf(0L, 500L shl 20, 1L shl 30, 5L shl 30)[i - 3]).remove("warned")
            }
            e.apply()
        }.show()
    }
}
