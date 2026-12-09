package ch.andri.zwischenwasser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zwei Benachrichtigungen:
 *  - Erinnerung: vibriert, wird von Garmin Connect auf die Fenix gespiegelt, mit Knöpfen
 *  - Status: ruhig und dauerhaft, damit du vom Sperrbildschirm aus schnell eintragen kannst
 */
object Notifs {
    private const val CH_REMIND = "erinnerung"
    private const val CH_STATUS = "status"
    private const val ID_REMIND = 1
    private const val ID_STATUS = 2
    private const val WATER_COLOR = 0xFF3FA9F5.toInt()

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val remind = NotificationChannel(CH_REMIND, "Wasser-Erinnerung", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Erinnert dich ans Wassertrinken (wird auf die Uhr gespiegelt)"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        val status = NotificationChannel(CH_STATUS, "Laufender Abend", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Zähler und Schnell-Knöpfe während der Abend läuft"
            setShowBadge(false)
        }
        nm.createNotificationChannel(remind)
        nm.createNotificationChannel(status)
    }

    fun reminder(c: Context) {
        channels(c)
        val water = Store.water(c)
        val drinks = Store.drinks(c)
        val track = Store.trackDrinks(c)
        val diff = drinks - water
        val text = when {
            track && diff >= 2 -> "Du bist $diff Drinks vor dem Wasser. Jetzt ein Glas 💧"
            track && diff == 1 -> "Ein Drink ohne Wasser dazwischen. Jetzt ein Glas 💧"
            else -> "Kurz ein Glas Wasser, dann weiter 🎉"
        }
        val b = Notification.Builder(c, CH_REMIND)
            .setSmallIcon(R.drawable.ic_drop)
            .setColor(WATER_COLOR)
            .setContentTitle("Zeit für ein Wasser 💧")
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(c))
            .addAction(action(c, R.drawable.ic_drop, "💧 Getrunken", AbendReceiver.ACTION_WATER, 101))
        if (track) b.addAction(action(c, R.drawable.ic_drink, "🍺 Drink", AbendReceiver.ACTION_DRINK, 102))
        nm(c).notify(ID_REMIND, b.build())
    }

    fun status(c: Context) {
        if (!Store.active(c)) {
            nm(c).cancel(ID_STATUS)
            return
        }
        channels(c)
        val track = Store.trackDrinks(c)
        val next = Store.nextAt(c)
        val counts = if (track) "💧 ${Store.water(c)}   🍺 ${Store.drinks(c)}" else "💧 ${Store.water(c)}"
        val nextTxt = if (next > 0) "Nächste Erinnerung ${time(next)}" else ""
        val b = Notification.Builder(c, CH_STATUS)
            .setSmallIcon(R.drawable.ic_drop)
            .setColor(WATER_COLOR)
            .setContentTitle(counts)
            .setContentText(nextTxt)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setLocalOnly(true) // nicht auf die Uhr spiegeln, nur die Erinnerung soll dort ankommen
            .setContentIntent(openApp(c))
            .addAction(action(c, R.drawable.ic_drop, "+ Wasser", AbendReceiver.ACTION_WATER, 101))
        if (track) b.addAction(action(c, R.drawable.ic_drink, "+ Drink", AbendReceiver.ACTION_DRINK, 102))
        nm(c).notify(ID_STATUS, b.build())
    }

    fun cancelReminder(c: Context) = nm(c).cancel(ID_REMIND)

    fun cancelAll(c: Context) {
        nm(c).cancel(ID_REMIND)
        nm(c).cancel(ID_STATUS)
    }

    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(ms))

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun action(c: Context, icon: Int, label: String, act: String, req: Int): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            c, req,
            Intent(c, AbendReceiver::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(Icon.createWithResource(c, icon), label, pi).build()
    }

    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
