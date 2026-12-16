package ch.andri.nochoffen

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Heute die Uhrzeit, sonst mit Wochentag oder Datum. */
fun clock(ctx: Context, t: Long): String {
    val time = DateFormat.getTimeFormat(ctx).format(Date(t))
    return when {
        DateUtils.isToday(t) -> time
        System.currentTimeMillis() - t < 6 * DAY -> SimpleDateFormat("EE", Locale.GERMAN).format(Date(t)) + " " + time
        else -> SimpleDateFormat("d.M.", Locale.GERMAN).format(Date(t)) + " " + time
    }
}

/** Seit wann der Chat wartet. */
fun since(ctx: Context, c: Chat) = (if (c.count > 1) "seit " else "") + clock(ctx, c.first)

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = later(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle) = later(ctx)

    private fun later(ctx: Context) {
        val wait = goAsync(); val app = ctx.applicationContext
        Store.io.execute { try { Store.get(app).prune(); refresh(app) } finally { wait.finish() } }
    }

    companion object {
        fun refresh(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, WidgetProvider::class.java))
            if (ids.isEmpty()) return
            val n = Store.get(ctx).chats().sumOf { it.count }
            val ok = Listener.allowed(ctx)
            for (id in ids) {
                val w = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val v = RemoteViews(ctx.packageName, R.layout.widget)
                v.setTextViewText(R.id.title, if (n == 0) (if (w in 1..149) "Offen" else "Noch offen") else if (w in 1..149) "$n offen" else "$n ungelesen")
                v.setTextViewText(R.id.empty_text, if (ok) "Alles gelesen" else "Zugriff fehlt")
                v.setViewVisibility(R.id.empty, if (n == 0) View.VISIBLE else View.GONE)
                v.setViewVisibility(R.id.list, if (n == 0) View.GONE else View.VISIBLE)
                v.setRemoteAdapter(R.id.list, Intent(ctx, WidgetService::class.java).setData(Uri.parse("noch-offen:$id")))
                val home = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                v.setOnClickPendingIntent(R.id.head, home)
                v.setOnClickPendingIntent(R.id.empty, home)
                // Muss veränderbar sein, damit jede Zeile ihren Chat einsetzen kann. Das Ziel ist fest.
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(ctx, 1,
                    Intent(ctx, ActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), mutable or PendingIntent.FLAG_UPDATE_CURRENT))
                m.updateAppWidget(id, v)
            }
            @Suppress("DEPRECATION") m.notifyAppWidgetViewDataChanged(ids, R.id.list)
        }
    }
}

class WidgetService : RemoteViewsService() {
    override fun onGetViewFactory(i: Intent): RemoteViewsFactory = Rows(applicationContext, i.data?.schemeSpecificPart?.toIntOrNull() ?: 0)
}

private class Rows(val ctx: Context, val id: Int) : RemoteViewsService.RemoteViewsFactory {
    private var rows = emptyList<Chat>()
    private var width = 0
    override fun onCreate() {}
    override fun onDestroy() {}
    override fun onDataSetChanged() {
        rows = Store.get(ctx).chats().take(50)
        width = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    }
    override fun getCount() = rows.size
    override fun getViewTypeCount() = 2
    override fun getLoadingView(): RemoteViews? = null
    override fun getItemId(i: Int) = rows.getOrNull(i)?.key.hashCode().toLong()
    override fun hasStableIds() = true
    override fun getViewAt(i: Int): RemoteViews {
        val c = rows.getOrNull(i) ?: return RemoteViews(ctx.packageName, R.layout.row)
        val v = RemoteViews(ctx.packageName, if (Store.get(ctx).isLate(c)) R.layout.row_hot else R.layout.row)
        v.setTextViewText(R.id.name, if (c.count > 1) "${c.title} (${c.count})" else c.title)
        val narrow = width in 1..219
        // Schmal bekommt der Name die ganze Zeile, die Zeit steht dann vor dem Text.
        v.setViewVisibility(R.id.time, if (narrow) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.time, since(ctx, c))
        v.setTextViewText(R.id.text, if (width in 150..219) "${clock(ctx, c.first)} · ${c.line}" else c.line)
        v.setInt(R.id.text, "setMaxLines", if (narrow) 3 else 2)
        val go = Intent().putExtra("key", c.key).putExtra("pkg", c.pkg)
        v.setOnClickFillInIntent(R.id.bubble, go)
        v.setOnClickFillInIntent(R.id.done, Intent(go).putExtra("done", true))
        v.setContentDescription(R.id.done, "${c.title} erledigt")
        return v
    }
}
