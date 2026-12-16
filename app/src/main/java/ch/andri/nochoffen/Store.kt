package ch.andri.nochoffen

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

const val DAY = 86_400_000L
const val KEEP_DAYS = 30

/** Eine aufgezeichnete Nachricht oder Benachrichtigung. */
data class Entry(
    val key: String, val pkg: String, val app: String, val title: String,
    val sender: String, val text: String, val time: Long,
)

/** Ein Chat mit mindestens einer ungelesenen Nachricht. */
data class Chat(
    val key: String, val pkg: String, val title: String, val sender: String,
    val text: String, val first: Long, val last: Long, val count: Int,
) {
    val line get() = if (sender.isNotEmpty() && sender != title) "$sender: $text" else text
}

/** Alles liegt nur in der privaten Datenbank der App. */
class Store private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "verlauf.db", null, 1) {
    private val prefs: SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE log(_id INTEGER PRIMARY KEY, nkey TEXT NOT NULL, pkg TEXT NOT NULL, app TEXT NOT NULL, title TEXT NOT NULL, " +
                "sender TEXT NOT NULL, text TEXT NOT NULL, time INTEGER NOT NULL, open INTEGER NOT NULL DEFAULT 0, " +
                "pinned INTEGER NOT NULL DEFAULT 0, UNIQUE(nkey, sender, text, time))"
        )
        db.execSQL("CREATE INDEX log_time ON log(time)")
        db.execSQL("CREATE INDEX log_open ON log(open)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    /** Speichert neu; bereits Bekanntes bleibt, wie es ist (Abgehaktes geht nicht wieder auf). */
    fun add(e: Entry, open: Boolean) {
        if (e.time < System.currentTimeMillis() - KEEP_DAYS * DAY) return
        writableDatabase.insertWithOnConflict("log", null, ContentValues().apply {
            put("nkey", e.key); put("pkg", e.pkg); put("app", e.app); put("title", e.title)
            put("sender", e.sender); put("text", e.text); put("time", e.time); put("open", if (open) 1 else 0)
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Gleicher Text derselben Benachrichtigung kurz zuvor: nur eine Aktualisierung. */
    fun repeated(e: Entry): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM log WHERE nkey=? AND title=? AND text=? AND abs(time-?)<300000 LIMIT 1",
        arrayOf(e.key, e.title, e.text, e.time.toString())
    ).use { it.moveToFirst() }

    fun reopen(key: String, since: Long) = exec("UPDATE log SET open=1 WHERE nkey=? AND time>=?", key, since)
    fun markRead(key: String) = exec("UPDATE log SET open=0 WHERE open=1 AND nkey=?", key)
    fun closeApp(pkg: String) = exec("UPDATE log SET open=0 WHERE open=1 AND pkg=?", pkg)
    fun closeAll() = exec("UPDATE log SET open=0 WHERE open=1")
    fun setPinned(id: Long, on: Boolean) = exec("UPDATE log SET pinned=? WHERE _id=?", if (on) 1 else 0, id)
    fun delete(id: Long) = exec("DELETE FROM log WHERE _id=?", id)
    fun clear() = exec("DELETE FROM log WHERE pinned=0 AND open=0")
    fun prune() = exec("DELETE FROM log WHERE pinned=0 AND time<?", System.currentTimeMillis() - KEEP_DAYS * DAY)
    private fun exec(sql: String, vararg a: Any) = writableDatabase.execSQL(sql, a)

    /** Offene Chats, der am längsten wartende zuerst. */
    fun chats(): List<Chat> {
        val rows = LinkedHashMap<String, Chat>()
        readableDatabase.rawQuery("SELECT nkey,pkg,title,sender,text,time FROM log WHERE open=1 ORDER BY time, _id", null).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(0); val old = rows[k]
                rows[k] = Chat(k, c.getString(1), c.getString(2), c.getString(3), c.getString(4),
                    old?.first ?: c.getLong(5), c.getLong(5), (old?.count ?: 0) + 1)
            }
        }
        return rows.values.toList()
    }

    fun history(search: String, pinnedOnly: Boolean = false): Cursor {
        val like = "%" + search.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        return readableDatabase.rawQuery(
            "SELECT _id,nkey,pkg,app,title,sender,text,time,open,pinned FROM log WHERE pinned>=CAST(?1 AS INTEGER) AND " +
                "(title LIKE ?2 ESCAPE '\\' OR text LIKE ?2 ESCAPE '\\' OR app LIKE ?2 ESCAPE '\\' OR sender LIKE ?2 ESCAPE '\\') " +
                "ORDER BY time DESC, _id DESC",
            arrayOf(if (pinnedOnly) "1" else "0", like)
        )
    }

    fun seenApps(): Map<String, String> = readableDatabase.rawQuery("SELECT pkg, max(app) FROM log GROUP BY pkg", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }

    /** Apps, deren Ungelesenes im Widget steht. */
    var watched: Set<String>
        get() = prefs.getStringSet("watched", null)?.toSet() ?: setOf("com.whatsapp", "com.whatsapp.w4b")
        set(v) = prefs.edit().putStringSet("watched", v).apply()

    /** Apps, die nicht in den Verlauf kommen. */
    var muted: Set<String>
        get() = prefs.getStringSet("muted", null)?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet("muted", v).apply()

    var lateHours: Int
        get() = prefs.getInt("late", 4)
        set(v) = prefs.edit().putInt("late", v).apply()

    fun isLate(c: Chat, now: Long = System.currentTimeMillis()) = now - c.first >= lateHours * 3_600_000L

    companion object {
        @Volatile private var one: Store? = null
        fun get(ctx: Context): Store = one ?: synchronized(this) { one ?: Store(ctx.applicationContext).also { one = it } }

        /** Alle Schreibzugriffe laufen nacheinander auf einem Thread. */
        val io = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        var onChange: (() -> Unit)? = null

        fun changed(ctx: Context) {
            WidgetProvider.refresh(ctx.applicationContext)
            main.post { onChange?.invoke() }
        }
    }
}
