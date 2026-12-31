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

    val debugLog = MutableStateFlow(prefs.getBoolean("debug.log", false))

    /** 充电 Live Updates（Android 16+ 流体云胶囊）。 */
    val liveUpdate = MutableStateFlow(prefs.getBoolean("live.update", true))

    /** 手动指定 VIN（17 位，去 I/O/Q）。空串 = 跟随桥自举。 */
    val manualVin = MutableStateFlow(prefs.getString("manual.vin", "") ?: "")

    private val _linkLines = MutableStateFlow<List<String>>(emptyList())
    val linkLines: StateFlow<List<String>> = _linkLines

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt("theme.mode", mode).apply()
        themeMode.value = mode
    }

    fun setDynamicColor(on: Boolean) {
        prefs.edit().putBoolean("dynamic.color", on).apply()
        dynamicColor.value = on
    }

    fun setDebugLog(on: Boolean) {
        prefs.edit().putBoolean("debug.log", on).apply()
        debugLog.value = on
    }

    fun setLiveUpdate(on: Boolean) {
        prefs.edit().putBoolean("live.update", on).apply()
        liveUpdate.value = on
    }

    fun setManualVin(vin: String) {
        prefs.edit().putString("manual.vin", vin).apply()
        manualVin.value = vin
    }

    fun log(line: String) {
        if (!debugLog.value) return
        val next = (_linkLines.value + listOf(line)).takeLast(200)
        _linkLines.value = next
    }
}
