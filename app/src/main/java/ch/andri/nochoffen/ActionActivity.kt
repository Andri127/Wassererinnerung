package ch.andri.nochoffen

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.os.Build
import android.os.Bundle

/** Unsichtbar: führt einen Tipp im Widget aus. */
class ActionActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val key = intent.getStringExtra("key"); val pkg = intent.getStringExtra("pkg")
        if (key != null && pkg != null) if (intent.getBooleanExtra("done", false)) done(this, key) else open(this, key, pkg)
        finish()
    }

    companion object {
        fun done(ctx: Context, key: String) {
            val app = ctx.applicationContext
            Store.io.execute { Store.get(app).markRead(key); Store.changed(app) }
        }

        /** Öffnet den Chat. Kennt die App das Sprungziel nicht mehr, öffnet sie die andere App, und der Eintrag bleibt offen. */
        fun open(act: Activity, key: String, pkg: String) {
            val pi = Listener.intents[key]
            if (pi != null) try {
                val o = ActivityOptions.makeBasic()
                if (Build.VERSION.SDK_INT >= 34) o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                act.startIntentSender(pi.intentSender, null, 0, 0, 0, o.toBundle())
                done(act, key)
                return
            } catch (e: Exception) { Listener.intents.remove(key) }
            act.packageManager.getLaunchIntentForPackage(pkg)?.let { act.startActivity(it) }
        }
    }
}
