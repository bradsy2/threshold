package app.threshold.vpn

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import app.threshold.MainActivity
import app.threshold.R
import app.threshold.model.LinkParser
import app.threshold.model.Store

/** Home-screen widget: status, server name and an on/off button. */
class ThresholdWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, views(context)) }
    }

    companion object {
        fun views(ctx: Context): RemoteViews {
            val on = State.connected.value
            val name = Store(ctx).lastServer?.let(LinkParser::parse)?.name ?: "сервер не выбран"
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_status, if (on) "ПОДКЛЮЧЕНО" else "ОТКЛЮЧЕНО")
            v.setTextColor(R.id.w_status, if (on) 0xFF39FFB0.toInt() else 0xFFEAF6FF.toInt())
            v.setTextViewText(R.id.w_server, name)
            v.setTextViewText(R.id.w_btn, if (on) "ВЫКЛ" else "ВКЛ")
            val open = PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val toggle = if (VpnService.prepare(ctx) != null) open
            else PendingIntent.getService(ctx, 7,
                Intent(ctx, ThresholdVpnService::class.java).setAction(ThresholdVpnService.ACTION_TOGGLE), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.w_btn, toggle)
            v.setOnClickPendingIntent(R.id.w_root, open)
            return v
        }

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ThresholdWidget::class.java))
            ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
        }
    }
}
