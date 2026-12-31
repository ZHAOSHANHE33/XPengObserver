package com.zhaoshanhe.xpengobserver

import android.app.Application
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.data.ChargingLiveUpdate

class ObserverApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // COUI M3 适配：创建 Compose UI 前初始化一次，COUI 组件随宿主
        // MaterialTheme（含壁纸动态色）自动更新。
        Coui.initialize(defaultStyle = CouiMaterial3Style())
        CarRepository.init(this)
        // 充电 Live Updates（Android 16+ 流体云）：随进程收集 MQTT 状态流。
        ChargingLiveUpdate.start(this)
    }
}
