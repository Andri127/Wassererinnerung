package ch.andri.zwischenwasser

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject

/** Die ganze Logik eines Abends: Start, Wasser, Drinks, Erinnerungen, Ende. */
object Abend {
    /** Nach einem Drink kommt spätestens nach so vielen Minuten eine Wasser-Erinnerung. */
    const val AFTER_DRINK_MIN = 10
    /** Läuft ein Abend länger, wird er automatisch beendet (falls du vergisst zu stoppen). */
    const val MAX_HOURS = 12

    private const val MIN = 60_000L

    fun start(c: Context) {
        val now = System.currentTimeMillis()
        Store.begin(c, now)
        schedule(c, now + Store.interval(c) * MIN)
        Notifs.status(c)
    }

    fun logWater(c: Context) {
        Store.addWater(c, 1)
        // Wasser getrunken: Timer beginnt von vorne
        schedule(c, System.currentTimeMillis() + Store.interval(c) * MIN)
        Notifs.cancelReminder(c)
        Notifs.status(c)
    }

    fun logDrink(c: Context) {
        Store.addDrink(c, 1)
        // Faustregel: nach jedem Drink ein Wasser, also bald erinnern
        val soon = System.currentTimeMillis() + AFTER_DRINK_MIN * MIN
        if (Store.nextAt(c) > soon) schedule(c, soon)
        Notifs.cancelReminder(c)
        Notifs.status(c)
    }

    fun undo(c: Context) {
        when (Store.lastAction(c)) {
            "water" -> Store.addWater(c, -1)
            "drink" -> Store.addDrink(c, -1)
        }
        Notifs.status(c)
    }

    fun stop(c: Context): JSONObject {
        alarmManager(c).cancel(alarmIntent(c))
        Notifs.cancelAll(c)
        return Store.finish(c, System.currentTimeMillis())
    }

    /** Wird vom Alarm aufgerufen. */
    fun onAlarm(c: Context) {
        if (!Store.active(c)) return
        val now = System.currentTimeMillis()
        if (now - Store.start(c) > MAX_HOURS * 60 * MIN) {
            stop(c)
            return
        }
        Notifs.reminder(c)
        schedule(c, now + Store.interval(c) * MIN)
        Notifs.status(c)
    }

    /** Nach Neustart des Handys oder App-Update die Erinnerung wiederherstellen. */
    fun restore(c: Context) {
        if (!Store.active(c)) return
        val earliest = System.currentTimeMillis() + MIN
        schedule(c, maxOf(Store.nextAt(c), earliest))
        Notifs.status(c)
    }

    fun canExact(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return alarmManager(c).canScheduleExactAlarms()
    }

    private fun schedule(c: Context, at: Long) {
        Store.setNextAt(c, at)
        val am = alarmManager(c)
        val pi = alarmIntent(c)
        try {
            if (canExact(c)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun alarmManager(c: Context) = c.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 100,
        Intent(c, AbendReceiver::class.java).setAction(AbendReceiver.ACTION_ALARM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
