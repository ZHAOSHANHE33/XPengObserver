package com.zhaoshanhe.xpengobserver.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import com.zhaoshanhe.xpengobserver.MainActivity
import com.zhaoshanhe.xpengobserver.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 充电进度 Live Updates（Android 16+ / ColorOS 流体云），从小鹏友平移。
 *
 * 数据源升级：不再经过 widget 快照落盘，直接 collect [CarRepository.status]——
 * 每条 st=19 下行合并完成都会触发 sync，充电态翻译成 promoted ongoing 通知。
 *
 * 不另起前台服务：MQTT 订阅随进程存活；App 被杀则胶囊停留在最后一帧，
 * 下次启动时先清掉残留再由 sync 决定是否重发（与小鹏友行为一致）。
 */
object ChargingLiveUpdate {

    private const val TAG = "XpengChargeLive"
    private const val CHANNEL_ID = "xpeng_charging_live"
    private const val NOTIFICATION_ID = 0x5A1C

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastKey: String? = null

    fun start(app: Context) {
        ensureChannel(app)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 进程重启先清掉上次可能残留的胶囊，再由 sync 决定是否重发。
        manager.cancel(NOTIFICATION_ID)
        scope.launch {
            CarRepository.status.collect { status ->
                runCatching { sync(app, status) }
            }
        }
        // 设置开关变化也要能撤卡
        scope.launch {
            CarRepository.settings.liveUpdate.collect {
                if (!it) clear(app) else sync(app, CarRepository.status.value)
            }
        }
    }

    private fun ensureChannel(ctx: Context) {
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "充电进度",
                // Live Updates 硬性要求：渠道不能是 IMPORTANCE_MIN。
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "充电时显示实时进度（流体云 / 实时通知）"
                setShowBadge(false)
            },
        )
    }

    private fun sync(ctx: Context, status: JSONObject?) {
        if (!CarRepository.settings.liveUpdate.value) return clear(ctx)
        if (status == null) return clear(ctx)
        val charge = status.optJSONObject("instant")?.optJSONObject("charge")
        val odometer = status.optJSONObject("instant")?.optJSONObject("odometer")
        val remain = charge?.optLong("time_to_complete_charge_min", -1L) ?: -1L
        val charging = remain > 0
        val soc = charge?.optInt("battery_soc", -1) ?: -1
        val rangeKm = odometer?.optInt("avalible_driving_distance", -1) ?: -1
        // 实时功率来自 interval.charge.charge_rate（约 3 秒一帧），单位尚未实证，
        // 暂按 kW 展示；取整数避免每帧抖动导致通知频繁重发。
        val rate = status.optJSONObject("interval")?.optJSONObject("charge")?.optDouble("charge_rate", Double.NaN)
        val power = rate?.takeIf { it.isFinite() && it > 0 }?.toInt()
        if (!charging) return clear(ctx)

        val key = "$soc|$remain|$power|$rangeKm"
        if (key == lastKey) return

        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 36 && !manager.canPostPromotedNotifications()) {
            // 用户在系统设置里关掉了本应用的「实时通知」：仍发普通持续通知，不强行拉设置页。
            Log.i(TAG, "promoted notifications disabled by user")
        }

        val pct = soc.coerceIn(0, 100)
        val title = buildString {
            append("正在充电")
            if (power != null) append(" · $power kW")
        }
        val text = buildString {
            append("$pct%")
            if (remain > 0) append(" · 约 $remain 分钟充满")
            if (rangeKm > 0) append(" · $rangeKm km")
        }

        val builder = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_charge_live)
            .setContentTitle(title)
            .setContentText(text)
            // Live Updates 硬性要求：ongoing + contentTitle + 无 RemoteViews +
            // 不 setColorized(true) + 非 groupSummary + 渠道非 IMPORTANCE_MIN。
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openApp(ctx))

        if (Build.VERSION.SDK_INT >= 36) {
            builder.setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgress(pct)
                    .addProgressSegment(
                        Notification.ProgressStyle.Segment(100).setColor(Color.parseColor("#34C759")),
                    )
                    .setProgressTrackerIcon(
                        Icon.createWithResource(ctx, R.drawable.ic_charge_live),
                    ),
            )
            // 状态栏胶囊文字建议 ≤ 7 字符，如 "68% 32m"。
            val chip = "$pct%" + if (remain > 0) " ${remain}m" else ""
            builder.setShortCriticalText(chip)
            builder.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
        } else {
            builder.setProgress(100, pct, false)
        }

        manager.notify(NOTIFICATION_ID, builder.build())
        lastKey = key
        Log.i(TAG, "posted $title | $text")
    }

    private fun clear(ctx: Context) {
        if (lastKey == null) return
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
        lastKey = null
        Log.i(TAG, "cancelled")
    }

    private fun openApp(ctx: Context): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }
}
