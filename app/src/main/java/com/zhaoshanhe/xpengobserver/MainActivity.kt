package com.zhaoshanhe.xpengobserver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.ui.MyAppTheme
import com.zhaoshanhe.xpengobserver.ui.RootScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        CarRepository.init(this)
        startKeepAliveIfEnabled()
        setContent {
            val themeMode by CarRepository.settings.themeMode.collectAsState()
            val dynamicColor by CarRepository.settings.dynamicColor.collectAsState()
            val colorStyle by CarRepository.settings.colorStyle.collectAsState()
            MyAppTheme(
                dark = when (themeMode) {
                    1 -> false
                    2 -> true
                    else -> androidx.compose.foundation.isSystemInDarkTheme()
                },
                dynamicColor = dynamicColor,
                colorStyle = colorStyle,
            ) {
                RootScreen()
            }
        }
    }

    /** 打开 App 时按设置启动旁听保活前台服务（开关在 设置→通知）。启动被平台拒绝时静默放弃，不闪退。 */
    private fun startKeepAliveIfEnabled() {
        if (CarRepository.settings.keepAlive.value) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    this, android.content.Intent(this, KeepAliveService::class.java),
                )
            }
        }
    }

    /** 充电 Live Updates 通知权限（API 33+ 运行时申请）。 */
    private fun requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { }.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
