package com.zhaoshanhe.xpengobserver

import android.app.Application
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui

class ObserverApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // COUI M3 适配：创建 Compose UI 前初始化一次，COUI 组件随宿主
        // MaterialTheme（含壁纸动态色）自动更新。
        Coui.initialize(defaultStyle = CouiMaterial3Style())
    }
}
