package ch.andri.nochoffen

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private val store by lazy { Store.get(this) }
    private lateinit var body: FrameLayout
    private lateinit var tabs: List<TextView>
    private var tab = 0
    private var search = ""
    private var history: CursorAdapter? = null
    private val icons = HashMap<String, Drawable?>()
    private val late = listOf(1, 2, 4, 8, 24)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        tab = state?.getInt("tab") ?: 0
        search = state?.getString("search").orEmpty()
        body = FrameLayout(this)
        val bar = LinearLayout(this).apply { setPadding(dp(12), dp(8), dp(12), dp(8)) }
        tabs = listOf("Offen", "Verlauf", "Apps").mapIndexed { i, s ->
            tv(s, 15f, R.color.ink, true).apply {
                gravity = Gravity.CENTER
                setOnClickListener { tab = i; show() }
                bar.addView(this, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
            }
        }
        setContentView(column(bar).apply { addView(body, LinearLayout.LayoutParams(-1, 0, 1f)) })
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab); out.putString("search", search)
    }

    override fun onResume() {
        super.onResume()
        if (Listener.allowed(this) && Listener.live == null) NotificationListenerService.requestRebind(Listener.component(this))
        Store.onChange = { if (tab == 1) reloadHistory() else if (tab == 0) show() }
        show()
        val app = applicationContext
        Store.io.execute { store.prune(); WidgetProvider.refresh(app) }
    }

    override fun onPause() { Store.onChange = null; super.onPause() }
    override fun onDestroy() { history?.changeCursor(null); super.onDestroy() }

    private fun show() {
        tabs.forEachIndexed { i, t ->
            t.setBackgroundResource(if (i == tab) R.drawable.bubble_accent else R.drawable.bubble_box)
            t.setTextColor(getColor(if (i == tab) R.color.on_accent else R.color.ink))
            t.isSelected = i == tab
        }
        history?.changeCursor(null); history = null
        body.removeAllViews()
        body.addView(when (tab) { 0 -> openPage(); 1 -> historyPage(); else -> appsPage() })
    }

    // --- Offen ---------------------------------------------------------------------------------

    private fun openPage(): View {
        val page = column().apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }
        if (!Listener.allowed(this)) page.addView(accessCard())
        val chats = store.chats()
        if (chats.isEmpty() && Listener.allowed(this))
            page.addView(tv("Alles gelesen", 17f, R.color.on_accent, true).apply {
                gravity = Gravity.CENTER; setBackgroundResource(R.drawable.bubble_accent); setPadding(dp(16), dp(28), dp(16), dp(28))
            }, gap())
        if (chats.isNotEmpty()) {
            val n = chats.sumOf { it.count }
            page.addView(tv("$n ungelesen", 28f, R.color.ink, true), gap())
            chats.forEach { c -> page.addView(chatRow(c)) }
            if (chats.size > 1) page.addView(button("Alle abhaken", false) {
                ask("Alle ${chats.size} Chats abhaken?", "Im Verlauf bleiben sie sichtbar.", "Abhaken") { write { closeAll() } }
            }, gap())
        }
        val pins = column()
        store.history("", true).use { c -> while (c.moveToNext()) { val r = Row(c); pins.addView(entryView(r, null, true)) } }
        if (pins.childCount > 0) {
            page.addView(tv("Angepinnt", 17f, R.color.ink, true), gap())
            page.addView(pins)
        }
        return ScrollView(this).apply { addView(page) }
    }

    private fun chatRow(c: Chat): View {
        val v = layoutInflater.inflate(if (store.isLate(c)) R.layout.row_hot else R.layout.row, body, false)
        v.findViewById<TextView>(R.id.name).text = if (c.count > 1) "${c.title} (${c.count})" else c.title
        v.findViewById<TextView>(R.id.time).text = clock(this, c.first)
        v.findViewById<TextView>(R.id.text).apply { text = c.line; maxLines = 4 }
        v.findViewById<View>(R.id.bubble).setOnClickListener { ActionActivity.open(this, c.key, c.pkg) }
        v.findViewById<View>(R.id.done).apply {
            contentDescription = "${c.title} erledigt"
            setOnClickListener { ActionActivity.done(this@MainActivity, c.key) }
        }
        return v
    }

    private fun accessCard() = column().apply {
        setBackgroundResource(R.drawable.bubble_box); setPadding(dp(16), dp(16), dp(16), dp(16)); layoutParams = gap()
        addView(tv("Zugriff auf Benachrichtigungen fehlt", 17f, R.color.ink, true))
        addView(tv("1. Auf «Zugriff geben» tippen und «Noch offen» einschalten.\n\n" +
            "2. Meldet Android «Eingeschränkte Einstellung»: zurück, «App-Info» öffnen, oben rechts auf ⋮ und " +
            "«Eingeschränkte Einstellungen zulassen». Danach Schritt 1 wiederholen.\n\n" +
            "Alles bleibt auf diesem Handy. Die App hat keine Internet-Berechtigung.", 15f, R.color.soft), gap(8))
        addView(button("Zugriff geben", true) { askAccess() }, gap(16))
        addView(button("App-Info", false) { start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }, gap(8))
    }

    private fun askAccess() {
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        if (Build.VERSION.SDK_INT >= 30) {
            val one = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, Listener.component(this).flattenToString())
            if (!start(one)) start(list)
        } else start(list)
    }

    private fun start(i: Intent) = try { startActivity(i); true } catch (e: Exception) { false }

    // --- Verlauf -------------------------------------------------------------------------------

    private class Row(c: Cursor) {
        val id = c.getLong(0); val key: String = c.getString(1); val pkg: String = c.getString(2); val app: String = c.getString(3)
        val title: String = c.getString(4); val sender: String = c.getString(5); val text: String = c.getString(6)
        val time = c.getLong(7); val pinned = c.getInt(9) == 1
        val line get() = if (sender.isNotEmpty() && sender != title) "$sender: $text" else text
    }

    private fun historyPage(): View {
        val field = EditText(this).apply {
            hint = "Suchen"; setText(search); setSingleLine(); textSize = 16f
            setTextColor(getColor(R.color.ink)); setHintTextColor(getColor(R.color.soft))
            setBackgroundResource(R.drawable.bubble_box); setPadding(dp(16), 0, dp(16), 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable) { search = s.toString(); reloadHistory() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        val none = tv("Keine Einträge", 15f, R.color.soft).apply { gravity = Gravity.CENTER }
        val a = object : CursorAdapter(this, store.history(search), 0) {
            override fun newView(ctx: android.content.Context, c: Cursor, p: ViewGroup): View = FrameLayout(this@MainActivity)
            override fun bindView(v: View, ctx: android.content.Context, c: Cursor) {
                val r = Row(c)
                val day = dayOf(r.time)
                val head = if (c.moveToPrevious()) day != dayOf(c.getLong(7)) else true
                c.moveToNext()
                (v as FrameLayout).apply { removeAllViews(); addView(entryView(r, if (head) day else null, false)) }
            }
        }
        history = a
        val list = ListView(this).apply {
            adapter = a; divider = null; setPadding(dp(16), 0, dp(16), dp(16)); clipToPadding = false
            selector = getDrawable(android.R.color.transparent)
            isFastScrollEnabled = true
        }
        return column().apply {
            addView(field, LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
            addView(FrameLayout(this@MainActivity).apply { addView(list); addView(none); list.emptyView = none }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    private fun reloadHistory() { history?.changeCursor(store.history(search)) }

    private fun dayOf(t: Long): String {
        val f = SimpleDateFormat("EEEE, d. MMMM", Locale.GERMAN); val s = f.format(Date(t)); val now = System.currentTimeMillis()
        return when (s) { f.format(Date(now)) -> "Heute"; f.format(Date(now - DAY)) -> "Gestern"; else -> s }
    }

    private fun entryView(r: Row, day: String?, full: Boolean): View {
        val box = LinearLayout(this).apply {
            setBackgroundResource(R.drawable.bubble_box); setPadding(dp(12), dp(10), dp(14), dp(10))
            addView(ImageView(context).apply { setImageDrawable(icon(r.pkg)) }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(12); topMargin = dp(2) })
            val time = if (full) clock(context, r.time) else DateFormat.getTimeFormat(context).format(Date(r.time))
            val top = LinearLayout(context).apply {
                addView(one(tv(r.title, 15f, R.color.ink, true)), LinearLayout.LayoutParams(0, -2, 1f))
                addView(tv(time, 13f, R.color.soft), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
            }
            addView(column(top).apply {
                if (r.line.isNotEmpty()) addView(tv(r.line, 14f, R.color.soft).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END })
                addView(one(tv(r.app + if (r.pinned && !full) " · angepinnt" else "", 13f, if (r.pinned && !full) R.color.accent else R.color.soft)))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener { detail(r) }
        }
        return column().apply {
            if (day != null) addView(tv(day, 15f, R.color.ink, true).apply { setPadding(0, dp(12), 0, dp(8)) })
            addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun detail(r: Row) {
        val text = tv(r.line + "\n\n" + r.app + ", " + clock(this, r.time), 16f, R.color.ink).apply {
            setTextIsSelectable(true); setPadding(dp(24), dp(12), dp(24), 0)
        }
        AlertDialog.Builder(this).setTitle(r.title).setView(ScrollView(this).apply { addView(text) })
            .setPositiveButton(if (r.pinned) "Lösen" else "Anpinnen") { _, _ -> write { setPinned(r.id, !r.pinned) } }
            .setNegativeButton("Löschen") { _, _ -> write { delete(r.id) } }
            .setNeutralButton("Öffnen") { _, _ -> ActionActivity.open(this, r.key, r.pkg) }
            .show()
    }

    // --- Apps ----------------------------------------------------------------------------------

    private class AppRow(val pkg: String, val name: String)

    private fun appsPage(): View {
        val page = column().apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }
        page.addView(tv("Hervorheben nach", 17f, R.color.ink, true), gap(8))
        val chips = LinearLayout(this)
        late.forEach { h ->
            val on = h == store.lateHours
            chips.addView(tv("$h Std.", 14f, if (on) R.color.on_accent else R.color.ink, on).apply {
                gravity = Gravity.CENTER; setBackgroundResource(if (on) R.drawable.bubble_accent else R.drawable.bubble_box)
                contentDescription = "Nach $h Stunden" + if (on) ", gewählt" else ""
                setOnClickListener { store.lateHours = h; val app = applicationContext; Store.io.execute { WidgetProvider.refresh(app) }; show() }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
        }
        page.addView(chips, gap(8))
        page.addView(tv("Deine Apps", 17f, R.color.ink, true), gap(24))
        page.addView(tv("«Widget» zeigt Ungelesenes unter Offen und im Widget. «Verlauf» zeichnet $KEEP_DAYS Tage auf.", 14f, R.color.soft), gap(4))
        val list = column(); page.addView(list, gap(8))
        page.addView(button("Verlauf löschen", false) {
            ask("Verlauf löschen?", "Offene und angepinnte Einträge bleiben. Das lässt sich nicht rückgängig machen.", "Löschen") { write { clear() } }
        }, gap(16))
        Thread {
            val pm = packageManager; val names = HashMap(store.seenApps())
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .forEach { names[it.activityInfo.packageName] = it.activityInfo.applicationInfo.loadLabel(pm).toString() }
            names.remove(packageName)
            val seen = store.seenApps().keys; val watched = store.watched
            val apps = names.map { AppRow(it.key, it.value) }
                .sortedWith(compareBy({ it.pkg !in watched }, { it.pkg !in seen }, { it.name.lowercase() }))
            runOnUiThread { if (!isDestroyed) apps.forEach { list.addView(appView(it)) } }
        }.start()
        return ScrollView(this).apply { addView(page) }
    }

    private fun appView(a: AppRow): View {
        val log = CheckBox(this); val pin = CheckBox(this)
        fun sync() {
            pin.isChecked = a.pkg in store.watched
            log.isChecked = pin.isChecked || a.pkg !in store.muted
            log.isEnabled = !pin.isChecked
        }
        listOf(pin to "Widget", log to "Verlauf").forEach { (c, s) ->
            c.text = s; c.textSize = 14f; c.setTextColor(getColor(R.color.soft)); c.contentDescription = "${a.name}: $s"; c.minHeight = dp(44)
        }
        pin.setOnClickListener {
            if (pin.isChecked) { store.watched += a.pkg; Listener.live?.rescan(a.pkg) }
            else { store.watched -= a.pkg; write { closeApp(a.pkg) } }
            sync()
        }
        log.setOnClickListener { if (log.isChecked) store.muted -= a.pkg else store.muted += a.pkg; sync() }
        sync()
        return LinearLayout(this).apply {
            setBackgroundResource(R.drawable.bubble_box); setPadding(dp(12), dp(8), dp(12), dp(4)); layoutParams = gap(8)
            addView(ImageView(context).apply { setImageDrawable(icon(a.pkg)) }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12); topMargin = dp(8) })
            addView(column(one(tv(a.name, 15f, R.color.ink, true)), LinearLayout(context).apply {
                addView(pin, LinearLayout.LayoutParams(0, -2, 1f)); addView(log, LinearLayout.LayoutParams(0, -2, 1f))
            }), LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    // --- Bausteine -----------------------------------------------------------------------------

    private fun write(f: Store.() -> Unit) { val app = applicationContext; Store.io.execute { Store.get(app).f(); Store.changed(app) } }

    private fun ask(title: String, text: String, yes: String, f: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton(yes) { _, _ -> f() }.setNegativeButton("Abbrechen", null).show()
    }

    private fun icon(pkg: String) = icons.getOrPut(pkg) { try { packageManager.getApplicationIcon(pkg) } catch (e: Exception) { getDrawable(R.drawable.ic_chat) } }
    private fun one(t: TextView) = t.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun gap(v: Int = 12) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(v); if (v == 12) bottomMargin = dp(8) }
    private fun column(vararg kids: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; kids.forEach { addView(it) } }
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun tv(s: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = sp; setTextColor(getColor(color)); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(s: String, main: Boolean, f: () -> Unit) = tv(s, 15f, if (main) R.color.on_accent else R.color.ink, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48)
        setBackgroundResource(if (main) R.drawable.bubble_accent else R.drawable.bubble_box); setOnClickListener { f() }
    }
}
