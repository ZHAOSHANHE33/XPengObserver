package com.zhaoshanhe.xpengobserver

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/**
 * 旁听保活前台服务（dataSync 类型）。
 *
 * 为什么需要：MQTT 连接与心跳线程全部活在应用进程里，进程被 ColorOS 冻结/杀掉
 * （后台几分钟内 o-stop）旁听就断了。小鹏友靠 BLE 前台服务把进程按住——前台服务
 * 是**应用在前台时启动**的，之后退后台一直存续，不需要用户给「允许自启动/后台运行」。
 * 我们没有蓝牙需求，用最轻的 dataSync 前台服务达成同样效果。
 *
 * 另外：息屏进 Doze 后 CPU 会休眠，心跳线程的 45 秒 sleep 被冻结、broker 等不到
 * PINGREQ 就断连（小鹏友源码实测过同样问题）。所以还要持一把 partial WakeLock，
 * 10 分钟周期性续期（Doze 会判超过 10 分钟的锁失效）。
 *
 * 设置页「后台保持连接」开关可随时停止；停止后行为回到「进程死即断线」。
 */
class KeepAliveService : Service() {

    companion object {
        private const val CHANNEL_ID = "xpeng_keepalive"
        private const val NOTIFICATION_ID = 0x5A1D
        private const val WAKELOCK_TIMEOUT_MS = 10 * 60 * 1000L
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val renewWakeLock = object : Runnable {
        override fun run() {
            acquireWakeLock()
            handler.postDelayed(this, WAKELOCK_TIMEOUT_MS - 60_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // targetSdk 37 / 新平台对 dataSync 类型有新限制：前台化失败绝不能把进程带崩
        //（v1.0.9 闪退根因）。逐级降级：显式类型 → 无类型 → 优雅退出，最多失去保活。
        val foregrounded = runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }.recoverCatching {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
        if (foregrounded.isFailure) {
            stopSelf()
            return START_NOT_STICKY
        }
        acquireWakeLock()
        handler.removeCallbacks(renewWakeLock)
        handler.postDelayed(renewWakeLock, WAKELOCK_TIMEOUT_MS - 60_000L)
        // START_STICKY：我们的 MQTT 在 Application.onCreate 里原生初始化（不像小鹏友
        // 的 RN 运行时必须等 Activity），进程被杀后系统拉起服务时整条链路能自愈。
        return START_STICKY
    }

    /** 重取：Doze 会把超过 10 分钟的 wakelock 判为失效，故到期前释放并重新获取。 */
    @Suppress("WakelockTimeout")
    private fun acquireWakeLock() {
        // 双保险：即使平台层再拦（权限/厂商策略），也只丢保活不丢命
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xpengobserver:keep-alive").apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_TIMEOUT_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        handler.removeCallbacks(renewWakeLock)
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onTimeout(startId: Int) {
        // dataSync 类型前台服务在 Android 15+ 有 6 小时上限，到期系统回调这里。
        // 同样逐级降级：续期失败就退出，不崩。
        val renewed = runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }.recoverCatching { startForeground(NOTIFICATION_ID, buildNotification()) }
        if (renewed.isFailure) stopSelf()
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "旁听连接",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "保持后台 MQTT 旁听连接；关闭通知即关闭后台保持"
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_charge_live)
            .setContentTitle("旁听连接保持中")
            .setContentText("与车辆的 MQTT 旁听链路在后台保持活跃")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }
}

