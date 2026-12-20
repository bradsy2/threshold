package app.threshold.vpn

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import app.threshold.MainActivity
import app.threshold.R

fun fmtSpeed(b: Long): String = when {
    b >= 1_048_576 -> "%.1f МБ/с".format(b / 1_048_576.0)
    b >= 1024 -> "%.0f КБ/с".format(b / 1024.0)
    else -> "$b Б/с"
}

object Notifier {
    private const val CH_VPN = "vpn"
    private const val CH_ALERTS = "alerts"
    private const val CH_WATCH = "watch"

    private fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_VPN, "Статус VPN", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "Подписка", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_WATCH, "Мониторинг сети", NotificationManager.IMPORTANCE_MIN))
    }

    private fun openApp(ctx: Context) =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun action(ctx: Context, code: Int, act: String, label: String): Notification.Action =
        Notification.Action.Builder(null as Icon?, label, PendingIntent.getService(ctx, code,
            Intent(ctx, ThresholdVpnService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE)).build()

    /** Ongoing notification: server name, live timer and speed, Disconnect and Next-server actions. */
    fun vpn(ctx: Context, server: String, since: Long, sub: String = ""): Notification {
        channels(ctx)
        val b = Notification.Builder(ctx, CH_VPN).setSmallIcon(R.drawable.ic_stat_vpn)
            .setLargeIcon(Icon.createWithResource(ctx, R.drawable.logo))
            .setContentTitle(server).setContentText("Подключено")
            .setContentIntent(openApp(ctx)).setOngoing(true).setShowWhen(true).setWhen(since).setUsesChronometer(true)
            .addAction(action(ctx, 1, ThresholdVpnService.ACTION_STOP, "Отключить"))
            .addAction(action(ctx, 2, ThresholdVpnService.ACTION_NEXT, "Следующий"))
        if (sub.isNotEmpty()) b.setSubText(sub)
        return b.build()
    }

    fun watch(ctx: Context): Notification {
        channels(ctx)
        return Notification.Builder(ctx, CH_WATCH).setSmallIcon(R.drawable.ic_stat_vpn)
            .setContentTitle("Threshold: автоподключение").setContentText("Слежу за сетью по вашим правилам")
            .setContentIntent(openApp(ctx)).setOngoing(true).build()
    }

    fun alert(ctx: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        channels(ctx)
        val n = Notification.Builder(ctx, CH_ALERTS).setSmallIcon(R.drawable.ic_stat_vpn).setContentTitle(title)
            .setContentText(text).setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
