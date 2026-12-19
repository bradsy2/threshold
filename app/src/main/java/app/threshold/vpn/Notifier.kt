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

object Notifier {
    private const val CH_VPN = "vpn"
    private const val CH_ALERTS = "alerts"

    private fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_VPN, "Статус VPN", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "Подписка", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(ctx: Context) =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** Ongoing notification with a live timer and a Disconnect button. */
    fun vpn(ctx: Context, server: String, since: Long): Notification {
        channels(ctx)
        val stop = PendingIntent.getService(ctx, 1,
            Intent(ctx, ThresholdVpnService::class.java).setAction(ThresholdVpnService.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(ctx, CH_VPN).setSmallIcon(R.drawable.ic_stat_vpn)
            .setLargeIcon(Icon.createWithResource(ctx, R.drawable.logo))
            .setContentTitle(server).setContentText("Подключено")
            .setContentIntent(openApp(ctx)).setOngoing(true).setShowWhen(true).setWhen(since).setUsesChronometer(true)
            .addAction(Notification.Action.Builder(null as Icon?, "Отключить", stop).build()).build()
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
