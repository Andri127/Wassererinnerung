package ch.andri.zwischenwasser

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Empfängt Alarm, Knöpfe aus der Benachrichtigung (auch von der Uhr) und Handy-Neustart. */
class AbendReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            ACTION_ALARM -> Abend.onAlarm(c)
            ACTION_WATER -> if (Store.active(c)) Abend.logWater(c)
            ACTION_DRINK -> if (Store.active(c)) Abend.logDrink(c)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> Abend.restore(c)
        }
    }

    companion object {
        const val ACTION_ALARM = "ch.andri.zwischenwasser.ALARM"
        const val ACTION_WATER = "ch.andri.zwischenwasser.WATER"
        const val ACTION_DRINK = "ch.andri.zwischenwasser.DRINK"
    }
}
