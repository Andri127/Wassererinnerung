package ch.andri.testsender

import android.app.*
import android.appwidget.*
import android.content.*
import android.os.Bundle
import android.view.Gravity
import android.widget.*

/** Nachgebaute Chat-Benachrichtigungen für den Emulator-Test. */
class Cmd : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("c", "Chats", NotificationManager.IMPORTANCE_DEFAULT))
        val now = System.currentTimeMillis(); val min = 60_000L
        fun tap(t: String) = PendingIntent.getActivity(ctx, t.hashCode(), Intent(ctx, Host::class.java).setAction("chat").putExtra("chat", t), PendingIntent.FLAG_IMMUTABLE)
        fun chat(tag: String, group: String?, msgs: List<Triple<String?, String, Long>>) {
            val st = Notification.MessagingStyle(Person.Builder().setName("Ich").build()).setConversationTitle(group).setGroupConversation(group != null)
            msgs.forEach { (w, t, at) -> st.addMessage(t, at, w?.let { Person.Builder().setName(it).build() }) }
            nm.notify(tag, 1, Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.sym_action_chat).setStyle(st)
                .setCategory("msg").setGroup("g").setContentIntent(tap(tag)).setAutoCancel(true).build())
        }
        fun summary() = nm.notify(null, 1, Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle("Chat-Test").setContentText("5 Nachrichten aus 3 Chats").setGroup("g").setGroupSummary(true).build())
        val base = ctx.getSharedPreferences("t", 0).run { if (!contains("b")) edit().putLong("b", now).commit(); getLong("b", now) }
        when (i.getStringExtra("do")) {
            "post" -> {
                chat("lena", null, listOf(Triple("Lena", "Kommst du am Samstag auch? Ich müsste bis heute Abend wissen, wie viele wir sind.", base - 300 * min)))
                chat("team", "Trainerteam (2 Nachrichten)", listOf(Triple("Marco", "Wer bringt die Matten mit?", base - 40 * min), Triple("Sara", "Ich kann erst ab 18 Uhr", base - 30 * min)))
                chat("tom", null, listOf(Triple("Tom", "Hast du das Video schon exportiert?", base - 5 * min)))
                summary()
            }
            "more" -> chat("tom", null, listOf(Triple("Tom", "Hast du das Video schon exportiert?", base - 5 * min), Triple("Tom", "Sonst mache ich es morgen", base)))
            "reply" -> chat("tom", null, listOf(Triple("Tom", "Hast du das Video schon exportiert?", base - 5 * min), Triple("Tom", "Sonst mache ich es morgen", base), Triple(null, "Ja, ist fertig", base + 1000)))
            "read" -> nm.cancel(i.getStringExtra("tag"), 1)
            "backup" -> nm.notify("bk", 9, Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Backup").setContentText("Backup abgeschlossen").build())
            "progress" -> nm.notify("pr", 8, Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Sichern").setContentText("40 %").setProgress(100, 40, false).build())
        }
    }
}

class Host : Activity() {
    private lateinit var host: AppWidgetHost
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (intent.action == "chat") { setContentView(TextView(this).apply { text = "Chat " + intent.getStringExtra("chat"); textSize = 30f }); return }
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        host = AppWidgetHost(this, 7); val m = AppWidgetManager.getInstance(this)
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(0xFFB8C4CE.toInt()); setPadding(0, (40 * d).toInt(), 0, 0) }
        for ((w, h) in listOf(170 to 190, 360 to 200, 130 to 110)) {
            val id = host.allocateAppWidgetId(); val cn = ComponentName("ch.andri.nochoffen", "ch.andri.nochoffen.WidgetProvider")
            val o = Bundle().apply { putInt("appWidgetMinWidth", w); putInt("appWidgetMaxWidth", w); putInt("appWidgetMinHeight", h); putInt("appWidgetMaxHeight", h) }
            if (!m.bindAppWidgetIdIfAllowed(id, cn, o)) { android.util.Log.e("HOST", "bind verweigert"); continue }
            val v = host.createView(this, id, m.getAppWidgetInfo(id)); v.setPadding(0, 0, 0, 0)
            col.addView(v, LinearLayout.LayoutParams((w * d).toInt(), (h * d).toInt()).apply { topMargin = (14 * d).toInt() })
        }
        setContentView(col)
    }
    override fun onStart() { super.onStart(); if (::host.isInitialized) host.startListening() }
}
