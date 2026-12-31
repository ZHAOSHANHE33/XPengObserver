package com.zhaoshanhe.xpengobserver

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.zhaoshanhe.xpengobserver.data.ChargingLiveUpdate

/**
 * 充电期保活前台服务（dataSync 类型）。
 *
 * v1.1.3 语义变更：不再常驻！由 CarRepository 的充电状态监视器在「检测到充电」时拉起，
 * 「充电结束」时自动 stopSelf——平时无常驻、无常驻通知、零开销。
 *
 * 为什么需要：充电实时帧只有进程活着才能收到。前台服务把进程按住，流体云胶囊才能
 * 一直滚动到拔枪。FGS 通知与流体云胶囊共用同一 id（0x5A1C），不产生第二条通知。
 *
 * 息屏 Doze 下 CPU 会休眠，心跳线程的 45 秒 sleep 被冻结、broker 等不到 PINGREQ
 * 就断连，所以持一把 partial WakeLock，10 分钟周期性续期（充电时手机往往也在充电，
 * Doze 温和，此方案够用）。
 */
class KeepAliveService : Service() {

    companion object {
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
        // targetSdk 37 / 新平台对 dataSync 类型有限制：前台化失败绝不能把进程带崩。
        // 逐级降级：显式类型 → 无类型 → 优雅退出，最多失去保活。
        val foregrounded = runCatching {
            startForeground(
                ChargingLiveUpdate.CAPSULE_NOTIFICATION_ID,
                ChargingLiveUpdate.foregroundNotification(this),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }.recoverCatching {
            startForeground(ChargingLiveUpdate.CAPSULE_NOTIFICATION_ID, ChargingLiveUpdate.foregroundNotification(this))
        }
        if (foregrounded.isFailure) {
            stopSelf()
            return START_NOT_STICKY
        }
        acquireWakeLock()
        handler.removeCallbacks(renewWakeLock)
        handler.postDelayed(renewWakeLock, WAKELOCK_TIMEOUT_MS - 60_000L)
        // START_STICKY：我们的 MQTT 在 Application.onCreate 里原生初始化，进程被杀后
        // 系统拉起服务时整条链路能自愈。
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
        // 充电场景下续期失败就退出，不崩。
        val renewed = runCatching {
            startForeground(
                ChargingLiveUpdate.CAPSULE_NOTIFICATION_ID,
                ChargingLiveUpdate.foregroundNotification(this),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }.recoverCatching {
            startForeground(ChargingLiveUpdate.CAPSULE_NOTIFICATION_ID, ChargingLiveUpdate.foregroundNotification(this))
        }
        if (renewed.isFailure) stopSelf()
    }
}
