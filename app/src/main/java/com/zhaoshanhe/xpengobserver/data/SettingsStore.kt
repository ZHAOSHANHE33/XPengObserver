package com.zhaoshanhe.xpengobserver.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 外观与诊断设置。SharedPreferences 存储，StateFlow 供 Compose 订阅。 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 0 = 跟随系统，1 = 浅色，2 = 深色。 */
    val themeMode = MutableStateFlow(prefs.getInt("theme.mode", 0))

    /** 随壁纸取色（Material You 动态色）。关闭后回落 COUI 凝光蓝白预设。 */
    val dynamicColor = MutableStateFlow(prefs.getBoolean("dynamic.color", true))

    /** 取色风格档位：0 跟随系统 / 1 表现 / 2 鲜艳 / 3 保真（见 ui/Theme.kt）。 */
    val colorStyle = MutableStateFlow(prefs.getInt("color.style", 0))

    val debugLog = MutableStateFlow(prefs.getBoolean("debug.log", false))

    /** 充电 Live Updates（Android 16+ 流体云胶囊）。 */
    val liveUpdate = MutableStateFlow(prefs.getBoolean("live.update", true))

    /** 后台保持连接（dataSync 前台服务常驻，进程不被冻结，MQTT 心跳随进程存活）。 */
    val keepAlive = MutableStateFlow(prefs.getBoolean("keep.alive", true))

    /** 手动指定 VIN（17 位，去 I/O/Q）。空串 = 跟随桥自举。 */
    val manualVin = MutableStateFlow(prefs.getString("manual.vin", "") ?: "")

    private val _linkLines = MutableStateFlow<List<String>>(emptyList())
    val linkLines: StateFlow<List<String>> = _linkLines

    /**
     * 旁听凭据本地缓存（key 与小鹏友一致，便于对照排查）。
     *
     * 为什么必须缓存：ColorOS 的 OplusAppStartupManager 会拦截经 ContentProvider
     * 拉起桥模块进程（小鹏友源码里对此有明确注释）。如果每次连接都只走 Provider 重读，
     * 桥进程一死就读不到凭据，应用永远卡在「等待官方 App 凭据」。
     * 所以：广播 / Provider 一旦拿到凭据就落盘，连接时缓存优先、Provider 只做刷新。
     */
    fun cacheCredential(json: String) {
        prefs.edit().putString("passive.credential.v1", json).apply()
    }

    fun cachedCredential(): String? =
        prefs.getString("passive.credential.v1", null)?.takeIf {
            it.contains("xmart:app:") && it.contains("\"password\"")
        }

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt("theme.mode", mode).apply()
        themeMode.value = mode
    }

    fun setDynamicColor(on: Boolean) {
        prefs.edit().putBoolean("dynamic.color", on).apply()
        dynamicColor.value = on
    }

    fun setColorStyle(style: Int) {
        prefs.edit().putInt("color.style", style).apply()
        colorStyle.value = style
    }

    fun setDebugLog(on: Boolean) {
        prefs.edit().putBoolean("debug.log", on).apply()
        debugLog.value = on
    }

    fun setLiveUpdate(on: Boolean) {
        prefs.edit().putBoolean("live.update", on).apply()
        liveUpdate.value = on
    }

    fun setKeepAlive(on: Boolean) {
        prefs.edit().putBoolean("keep.alive", on).apply()
        keepAlive.value = on
    }

    fun setManualVin(vin: String) {
        prefs.edit().putString("manual.vin", vin).apply()
        manualVin.value = vin
    }

    fun clearLog() {
        _linkLines.value = emptyList()
    }

    fun log(line: String) {
        if (!debugLog.value) return
        val next = (_linkLines.value + listOf(line)).takeLast(200)
        _linkLines.value = next
    }
}
