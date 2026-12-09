package ch.andri.zwischenwasser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Speichert den laufenden Abend und die Historie lokal auf dem Handy. */
object Store {
    private const val FILE = "abend"
    private const val MAX_HISTORY = 30

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun active(c: Context) = prefs(c).getBoolean("active", false)
    fun start(c: Context) = prefs(c).getLong("start", 0L)
    fun water(c: Context) = prefs(c).getInt("water", 0)
    fun drinks(c: Context) = prefs(c).getInt("drinks", 0)
    fun nextAt(c: Context) = prefs(c).getLong("nextAt", 0L)
    fun lastAction(c: Context): String? = prefs(c).getString("last", null)

    fun interval(c: Context) = prefs(c).getInt("interval", 30)
    fun setInterval(c: Context, minutes: Int) = prefs(c).edit().putInt("interval", minutes).apply()

    fun trackDrinks(c: Context) = prefs(c).getBoolean("trackDrinks", true)
    fun setTrackDrinks(c: Context, on: Boolean) = prefs(c).edit().putBoolean("trackDrinks", on).apply()

    fun setNextAt(c: Context, at: Long) = prefs(c).edit().putLong("nextAt", at).apply()

    fun begin(c: Context, now: Long) {
        prefs(c).edit()
            .putBoolean("active", true)
            .putLong("start", now)
            .putInt("water", 0)
            .putInt("drinks", 0)
            .remove("last")
            .apply()
    }

    fun addWater(c: Context, delta: Int) {
        val v = (water(c) + delta).coerceAtLeast(0)
        prefs(c).edit().putInt("water", v).putString("last", if (delta > 0) "water" else null).apply()
    }

    fun addDrink(c: Context, delta: Int) {
        val v = (drinks(c) + delta).coerceAtLeast(0)
        prefs(c).edit().putInt("drinks", v).putString("last", if (delta > 0) "drink" else null).apply()
    }

    /** Beendet den Abend, legt ihn in der Historie ab und gibt die Zusammenfassung zurück. */
    fun finish(c: Context, now: Long): JSONObject {
        val night = JSONObject()
            .put("start", start(c))
            .put("end", now)
            .put("water", water(c))
            .put("drinks", drinks(c))
            .put("track", trackDrinks(c))
        val old = history(c)
        val arr = JSONArray()
        (old + night).takeLast(MAX_HISTORY).forEach { arr.put(it) }
        prefs(c).edit()
            .putBoolean("active", false)
            .putString("history", arr.toString())
            .remove("last")
            .putLong("nextAt", 0L)
            .apply()
        return night
    }

    fun history(c: Context): List<JSONObject> {
        val raw = prefs(c).getString("history", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
