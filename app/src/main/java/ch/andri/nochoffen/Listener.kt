package ch.andri.nochoffen

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

class Listener : NotificationListenerService() {
    private val store by lazy { Store.get(this) }
    private val summaryReason = ConcurrentHashMap<String, Int>()
    private var lastPrune = 0L

    override fun onListenerConnected() {
        live = this
        rescan(null)
    }

    override fun onListenerDisconnected() { live = null }
    override fun onDestroy() { live = null; super.onDestroy() }

    /** Liest, was gerade in der Leiste steht. Mit reopen: macht es für eine neu angepinnte App offen. */
    fun rescan(reopen: String?) {
        val all = try { activeNotifications ?: return } catch (e: RuntimeException) { return }
        Store.io.execute {
            all.forEach { sbn ->
                record(sbn, all)
                if (sbn.packageName == reopen && isMessage(sbn)) store.reopen(sbn.key, System.currentTimeMillis() - DAY)
            }
            Store.changed(this)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Store.io.execute { if (record(sbn, null)) Store.changed(this) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, map: RankingMap?, reason: Int) {
        val summary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        if (summary) { summaryReason[sbn.groupKey] = reason; return }
        // Nur wenn die App selbst aufräumt oder die Nachricht angetippt wurde, gilt sie als gelesen.
        // Weggewischt (auch auf der Uhr), Neustart und Ähnliches lassen sie offen.
        val why = if (reason == REASON_GROUP_SUMMARY_CANCELED && summaryReason[sbn.groupKey] in BY_APP) REASON_APP_CANCEL else reason
        if (why !in BY_APP && why != REASON_CLICK) return
        Store.io.execute { store.markRead(sbn.key); Store.changed(this) }
    }

    private fun record(sbn: StatusBarNotification, active: Array<StatusBarNotification>?): Boolean {
        val n = sbn.notification; val x = n.extras; val pkg = sbn.packageName
        val watched = pkg in store.watched
        if (pkg == packageName || (!watched && pkg in store.muted)) return false
        val busy = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
        if (n.flags and busy != 0 || x.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || n.category in NOISE) return false
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            val others = active ?: try { activeNotifications } catch (e: RuntimeException) { null }
            if (watched || others?.any { it.groupKey == sbn.groupKey && it.key != sbn.key } == true) return false
        }
        n.contentIntent?.let { intents[sbn.key] = it }

        val app = label(this, pkg)
        val title = clean(x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: x.getCharSequence(Notification.EXTRA_TITLE))
            .replace(Regex("\\s*\\(\\d+\\s+\\p{L}+\\)$"), "").ifEmpty { app }
        val open = watched && isMessage(sbn)
        val msgs = messages(x)
        if (msgs.isNotEmpty()) {
            for (m in msgs) if (m.sender != null && m.text.isNotEmpty())
                store.add(Entry(sbn.key, pkg, app, title, m.sender, m.text, if (m.time > 0) m.time else sbn.postTime), open)
            // Die letzte Nachricht ist von dir selbst: beantwortet.
            if (msgs.last().sender == null) store.markRead(sbn.key)
        } else {
            val lines = x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n") { clean(it) }
            val text = clean(x.getCharSequence(Notification.EXTRA_BIG_TEXT)).ifEmpty { lines.orEmpty() }
                .ifEmpty { clean(x.getCharSequence(Notification.EXTRA_TEXT)) }
            if (text.isEmpty() && title == app) return false
            val e = Entry(sbn.key, pkg, app, title, "", text, if (n.`when` in 1..sbn.postTime) n.`when` else sbn.postTime)
            if (store.repeated(e)) return false
            store.add(e, open)
        }
        val now = System.currentTimeMillis()
        if (now - lastPrune > 3_600_000) { lastPrune = now; store.prune() }
        return true
    }

    private fun isMessage(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        // WhatsApp meldet auch Backups und Hinweise: nur Nachrichten und verpasste Anrufe zählen.
        return !sbn.packageName.startsWith("com.whatsapp") || messages(n.extras).isNotEmpty() ||
            n.category == Notification.CATEGORY_MESSAGE || n.category == "missed_call"
    }

    private class Msg(val sender: String?, val text: String, val time: Long)

    @Suppress("DEPRECATION")
    private fun messages(x: Bundle): List<Msg> = x.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty().mapNotNull { p ->
        val b = p as? Bundle ?: return@mapNotNull null
        val person = if (Build.VERSION.SDK_INT >= 28) b.getParcelable<Person>("sender_person")?.name else null
        val who = person ?: b.getCharSequence("sender")
        val text = clean(b.getCharSequence("text")).ifEmpty { if (b.getString("type") != null) "Medien" else "" }
        Msg(who?.let { clean(it) }, text, b.getLong("time"))
    }

    companion object {
        private val BY_APP = setOf(REASON_APP_CANCEL, REASON_APP_CANCEL_ALL)
        private val NOISE = setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE, Notification.CATEGORY_CALL)

        @Volatile var live: Listener? = null
            private set

        /** Sprungziele in den Chat. Nur im Speicher, nach einem Neustart öffnet ein Tipp die App. */
        val intents = ConcurrentHashMap<String, PendingIntent>()

        fun component(ctx: Context) = ComponentName(ctx, Listener::class.java)
        fun allowed(ctx: Context): Boolean =
            Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty()
                .split(":").any { ComponentName.unflattenFromString(it) == component(ctx) }

        fun label(ctx: Context, pkg: String): String = try {
            ctx.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
        } catch (e: Exception) { pkg }

        private fun clean(s: CharSequence?) = s?.toString().orEmpty().replace(Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "").trim()
    }
}
