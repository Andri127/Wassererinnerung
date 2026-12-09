package ch.andri.zwischenwasser

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private object C {
        val BG = Color.parseColor("#0F1B26")
        val CARD = Color.parseColor("#1A2A38")
        val WATER = Color.parseColor("#3FA9F5")
        val DRINK = Color.parseColor("#F2A33A")
        val TEXT = Color.WHITE
        val MUTED = Color.parseColor("#8FA3B5")
        val WARN = Color.parseColor("#E5604D")
    }

    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val renderNow = Runnable { render() }
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifs.channels(this)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(C.BG)
            isFillViewport = true
            fitsSystemWindows = true
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        scroll.addView(root, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(scroll)
        if (!notificationsAllowed() && Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        Store.prefs(this).registerOnSharedPreferenceChangeListener(this)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(this)
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(renderNow)
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        handler.removeCallbacks(renderNow)
        handler.post(renderNow)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    // ---------------------------------------------------------------- Screens

    private fun render() {
        root.removeAllViews()
        if (Store.active(this)) renderActive() else renderIdle()
    }

    private fun renderIdle() {
        root.addView(tv("Zwischenwasser", 30f, C.TEXT, true))
        root.addView(tv("Starte den Abend. Ich erinnere dich regelmässig an ein Glas Wasser, auch auf der Uhr.", 15f, C.MUTED).apply {
            setPadding(0, dp(6), 0, 0)
        })

        permissionWarnings()

        root.addView(section("Erinnerung alle"))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val current = Store.interval(this)
        listOf(20, 30, 45, 60).forEach { m ->
            val selected = m == current
            chips.addView(tv("$m min", 16f, if (selected) C.BG else C.TEXT, true).apply {
                gravity = Gravity.CENTER
                background = rounded(if (selected) C.WATER else C.CARD, 12)
                setOnClickListener { Store.setInterval(this@MainActivity, m) }
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    marginStart = dp(4); marginEnd = dp(4)
                }
            })
        }
        root.addView(chips)

        root.addView(Switch(this).apply {
            text = "Drinks mitzählen"
            textSize = 17f
            setTextColor(C.TEXT)
            isChecked = Store.trackDrinks(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Store.setTrackDrinks(this@MainActivity, on) }
            setPadding(dp(4), dp(20), dp(4), dp(4))
        })
        root.addView(tv("Wenn aktiv, erinnert dich die App 10 Minuten nach jedem Drink an ein Wasser.", 13f, C.MUTED).apply {
            setPadding(dp(4), 0, dp(4), 0)
        })

        root.addView(bigButton("Abend starten 🎉", C.WATER, C.BG, 72) { Abend.start(this) })

        val history = Store.history(this).takeLast(5).reversed()
        if (history.isNotEmpty()) {
            root.addView(section("Letzte Abende"))
            history.forEach { root.addView(historyRow(it)) }
        }
    }

    private fun renderActive() {
        val now = System.currentTimeMillis()
        val start = Store.start(this)
        val water = Store.water(this)
        val drinks = Store.drinks(this)
        val track = Store.trackDrinks(this)

        root.addView(tv("Abend läuft", 30f, C.TEXT, true))
        root.addView(tv("seit ${duration(now - start)} · Start ${Notifs.time(start)}", 15f, C.MUTED).apply {
            setPadding(0, dp(6), 0, dp(16))
        })

        permissionWarnings()

        val counters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        counters.addView(counter(water, "Wasser 💧", C.WATER))
        if (track) counters.addView(counter(drinks, "Drinks 🍺", C.DRINK))
        root.addView(counters)

        if (track) {
            val diff = drinks - water
            val (msg, color) = when {
                diff >= 2 -> "Du bist $diff Drinks vor dem Wasser. Jetzt ein Glas trinken." to C.WARN
                diff == 1 -> "Nächstes Getränk: Wasser 💧" to C.DRINK
                else -> "Gut im Rhythmus 👌" to C.WATER
            }
            root.addView(tv(msg, 17f, color, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(4))
            })
        }

        root.addView(bigButton("+ Wasser 💧", C.WATER, C.BG, 80) { Abend.logWater(this) })
        if (track) root.addView(bigButton("+ Drink 🍺", C.DRINK, C.BG, 64) { Abend.logDrink(this) })

        val next = Store.nextAt(this)
        if (next > 0) {
            val inMin = ((next - now) / 60_000L).coerceAtLeast(0)
            root.addView(tv("Nächste Erinnerung ${Notifs.time(next)} (in $inMin min)", 15f, C.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, 0)
            })
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(24), 0, 0)
        }
        val last = Store.lastAction(this)
        if (last != null) {
            row.addView(smallButton("Rückgängig (${if (last == "water") "Wasser" else "Drink"})") { Abend.undo(this) })
        }
        row.addView(smallButton("Abend beenden") { confirmStop() })
        root.addView(row)
    }

    // ---------------------------------------------------------------- Dialoge

    private fun confirmStop() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Abend beenden?")
            .setMessage("Die Erinnerungen hören auf und der Abend wird gespeichert.")
            .setPositiveButton("Beenden") { _, _ -> showSummary(Abend.stop(this)) }
            .setNegativeButton("Weiter feiern", null)
            .show()
    }

    private fun showSummary(n: JSONObject) {
        val water = n.optInt("water")
        val drinks = n.optInt("drinks")
        val track = n.optBoolean("track", true)
        val dur = duration(n.optLong("end") - n.optLong("start"))
        val text = buildString {
            append("Dauer: $dur\n")
            append("Wasser: $water 💧\n")
            if (track) {
                append("Drinks: $drinks 🍺\n\n")
                append(
                    when {
                        drinks == 0 -> "Alkoholfreier Abend. Stark 💪"
                        water >= drinks -> "Mindestens ein Wasser pro Drink. Sehr gut gemacht."
                        else -> "${drinks - water} Drinks ohne Wasser dazwischen. Nächstes Mal etwas mehr 💧"
                    }
                )
                append("\n\nTrink vor dem Schlafen noch ein grosses Glas Wasser.")
            }
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Gut heimgekommen? 🏠")
            .setMessage(text)
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------------------------------------------------------------- Bausteine

    private fun permissionWarnings() {
        if (!notificationsAllowed()) {
            root.addView(warning("Benachrichtigungen sind aus. Ohne sie gibt es keine Erinnerung, auch nicht auf der Uhr. Tippen zum Erlauben.") {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            })
        }
        if (!Abend.canExact(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            root.addView(warning("Erinnerungen können sich um ein paar Minuten verspäten. Tippen, um pünktliche Erinnerungen zu erlauben.") {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                )
            })
        }
    }

    private fun notificationsAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun historyRow(n: JSONObject): View {
        val start = n.optLong("start")
        val date = SimpleDateFormat("EE dd.MM.", Locale.GERMAN).format(Date(start))
        val dur = duration(n.optLong("end") - start)
        val parts = mutableListOf(date, "${n.optInt("water")} 💧")
        if (n.optBoolean("track", true)) parts.add("${n.optInt("drinks")} 🍺")
        parts.add(dur)
        return tv(parts.joinToString("  ·  "), 15f, C.TEXT).apply {
            background = rounded(C.CARD, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }
    }

    private fun counter(n: Int, label: String, color: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = rounded(C.CARD, 18)
        setPadding(0, dp(18), 0, dp(18))
        addView(tv(n.toString(), 52f, color, true))
        addView(tv(label, 15f, C.MUTED))
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = dp(4); marginEnd = dp(4)
        }
    }

    private fun section(title: String) = tv(title.uppercase(Locale.GERMAN), 13f, C.MUTED, true).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(28), 0, dp(10))
    }

    private fun warning(text: String, onClick: () -> Unit) = tv(text, 14f, C.TEXT).apply {
        background = rounded(C.CARD, 12).apply { setStroke(dp(2), C.WARN) }
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) }
    }

    private fun bigButton(label: String, color: Int, textColor: Int, height: Int, onClick: () -> Unit) =
        tv(label, 22f, textColor, true).apply {
            gravity = Gravity.CENTER
            background = rounded(color, 18)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(height)).apply { topMargin = dp(14) }
        }

    private fun smallButton(label: String, onClick: () -> Unit) = tv(label, 15f, C.TEXT, true).apply {
        gravity = Gravity.CENTER
        background = rounded(C.CARD, 12)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            marginStart = dp(4); marginEnd = dp(4)
        }
    }

    private fun tv(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun duration(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0)
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}h ${m}min" else "$m min"
    }
}
