package com.zhaoshanhe.xpeng.mqttbridge

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 模块控制面板：凭据状态、各进程 Hook 状态、调试日志开关、一键打开小鹏友。
 * 不显示密码等敏感字段，只看是否已捕获及 uid / 有效期 / hook 是否挂上。
 */
class MainActivity : Activity() {

    companion object {
        private const val UI_PREFS = "bridge_ui"
        private const val KEY_DEBUG = "debug_log"
        private const val ACTION_DEBUG_LOG = "com.zhaoshanhe.xpeng.mqttbridge.action.DEBUG_LOG"
        private const val OFFICIAL_PKG = "com.xiaopeng.mycarinfo"
    }

    private lateinit var statusView: TextView
    private lateinit var debugCheck: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.rgb(0xF6, 0xF0, 0xEA))
        }
        val title = TextView(this).apply {
            text = "小鹏 MQTT 旁听桥"
            textSize = 22f
            setTextColor(Color.rgb(0x2A, 0x26, 0x22))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        statusView = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(0x4A, 0x42, 0x38))
            setPadding(0, pad, 0, pad)
            setTextIsSelectable(true)
        }
        debugCheck = CheckBox(this).apply {
            text = "启用调试日志（默认关闭）"
            isChecked = isDebugChecked()
            setOnCheckedChangeListener { _, checked -> applyDebugLog(checked) }
        }
        val openCompanion = Button(this).apply {
            text = "打开小鹏友（旁听版）"
            setOnClickListener { launchPackage("com.logiconsole.xpcarinfo") }
        }
        val openObserver = Button(this).apply {
            text = "打开我的小鹏"
            setOnClickListener { launchPackage("com.zhaoshanhe.xpengobserver") }
        }
        val openOfficial = Button(this).apply {
            text = "打开小鹏官方 App"
            setOnClickListener { launchPackage("com.xiaopeng.mycarinfo") }
        }
        val grantFiles = Button(this).apply {
            text = "授予所有文件访问权限（读取桥状态）"
            setOnClickListener { openAllFilesSettings() }
        }
        val refresh = Button(this).apply {
            text = "刷新状态"
            setOnClickListener { refreshStatus() }
        }
        root.addView(title)
        root.addView(statusView)
        root.addView(debugCheck)
        root.addView(openCompanion)
        root.addView(openObserver)
        root.addView(openOfficial)
        root.addView(grantFiles)
        root.addView(refresh)
        val scroll = ScrollView(this).apply {
            // targetSdk 36 强制 edge-to-edge：不处理 insets 标题会顶到状态栏下面。
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
            addView(root)
        }
        setContentView(scroll)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        // onResume 里回填勾选状态时不能触发监听器，否则会把已保存的开关又写回去。
        debugCheck.setOnCheckedChangeListener(null)
        debugCheck.isChecked = isDebugChecked()
        debugCheck.setOnCheckedChangeListener { _, checked -> applyDebugLog(checked) }
        refreshStatus()
    }

    private fun isDebugChecked(): Boolean =
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).getBoolean(KEY_DEBUG, false)

    private fun applyDebugLog(checked: Boolean) {
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_DEBUG, checked).apply()
        // 兼容旧版 MediaStore 开关文件；真正实时生效走显式广播到官方 App 进程。
        runCatching { BridgePrefs.setDebugLog(this, checked) }
        runCatching {
            sendBroadcast(
                Intent(ACTION_DEBUG_LOG).setPackage(OFFICIAL_PKG).putExtra("enabled", checked),
            )
        }
    }

    private fun downloadDir(): File =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    private fun isCredential(json: String?): Boolean =
        !json.isNullOrBlank() && json.contains("xmart:app:") && json.contains("\"password\"")

    private fun refreshStatus() {
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        val manager = Environment.isExternalStorageManager()
        val sb = StringBuilder()
        sb.append("模块版本：").append(version).append('\n')
        sb.append("所有文件访问权限：")
            .append(if (manager) "已授予 ✅" else "未授予（读取桥状态需要，点下方按钮授权）")
            .append("\n\n")

        val raw = readCredentialJson()
        if (raw == null) {
            sb.append("【凭据】尚未捕获 ⚠️\n")
            sb.append("请确认 LSPosed 中已启用本模块并勾选「小鹏汽车」，然后强行停止官方 App 再重新打开、刷新车况。\n")
            sb.append("注意：更新模块后必须重启官方 App 进程，旧进程仍在运行旧代码。\n\n")
        } else {
            runCatching {
                val o = JSONObject(raw)
                val uid = o.optString("clientId").split(":").getOrElse(2) { "?" }
                val expire = o.optLong("expireTime", 0L)
                val expireText = if (expire > 0) {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(expire))
                } else "由官方 App 会话决定"
                val vin = o.optString("vin", "")
                sb.append("【凭据】已捕获 ✅\nuid：").append(uid)
                    .append("\nVIN：").append(vin.ifBlank { "未捕获（需官方 App 刷新一次车况）" })
                    .append("\n有效期上限：").append(expireText).append("\n\n")
            }.onFailure {
                sb.append("【凭据】文件存在但解析异常 ⚠️\n\n")
            }
        }

        val statuses = readStatusByProc()
        if (statuses.isEmpty()) {
            sb.append("【桥运行状态】")
            sb.append(
                if (manager) "未读取到状态文件（官方 App 可能还没在模块生效后启动过）"
                else "需要授予所有文件访问权限后才能读取",
            )
        } else {
            sb.append("【桥运行状态】\n")
            statuses.forEach { s ->
                val proc = s.optString("proc", "?")
                val okhttp = s.optString("okhttp", "pending")
                val paho = s.optString("paho", "pending")
                val okO = okhttp == "ok"
                val okP = paho == "ok"
                sb.append("• ").append(proc).append("：")
                sb.append("OkHttp ").append(if (okO) "已挂 ✅" else "未挂 ❌")
                sb.append(" / Paho ").append(if (okP) "已挂 ✅" else "未挂 ❌")
                if (!okO && okhttp != "pending") sb.append("\n    okhttp: ").append(okhttp.take(100))
                if (!okP && paho != "pending") sb.append("\n    paho: ").append(paho.take(100))
                val pm = s.optString("lastMatch", "")
                if (pm.isNotBlank()) sb.append("\n    最近命中：").append(pm)
                val httpHits = s.optInt("httpMatched", 0)
                if (httpHits > 0) sb.append("\n    HTTP 命中次数：").append(httpHits)
                val svin = s.optString("vin", "")
                if (svin.isNotBlank()) sb.append("\n    VIN：").append(svin)
                val pub = s.optLong("publishedAt", 0L)
                if (pub > 0) {
                    sb.append("\n    已发布凭据：")
                        .append(SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(pub)))
                }
                val err = s.optString("lastError", "")
                if (err.isNotBlank()) sb.append("\n    最近错误：").append(err.take(120))
                sb.append('\n')
            }
            sb.append("\n若 OkHttp/Paho 已挂但仍未捕获，请打开官方 App 刷新车况（进入车辆页/下拉）后再点「刷新状态」。")
        }
        statusView.text = sb.toString()
    }

    private fun putLatest(map: HashMap<String, JSONObject>, obj: JSONObject) {
        val proc = obj.optString("proc", "?")
        val old = map[proc]
        if (old == null || obj.optLong("updatedAt") > old.optLong("updatedAt")) map[proc] = obj
    }

    /** 每个进程最近一次写入的桥状态；优先直读 Download，失败再走 MediaStore。 */
    private fun readStatusByProc(): List<JSONObject> {
        val byProc = HashMap<String, JSONObject>()
        val dir = downloadDir()
        if (Environment.isExternalStorageManager() && dir.isDirectory) {
            dir.listFiles { f ->
                f.isFile && f.name.startsWith("xpeng-bridge-status-") && f.name.endsWith(".json")
            }?.forEach { f ->
                runCatching { JSONObject(f.readText(Charsets.UTF_8)) }.getOrNull()?.let { putLatest(byProc, it) }
            }
        }
        if (byProc.isEmpty()) {
            runCatching {
                contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Downloads._ID),
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                    arrayOf("xpeng-bridge-status-%"),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val uri = Uri.withAppendedPath(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            c.getLong(0).toString(),
                        )
                        val text = contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: continue
                        runCatching { JSONObject(text) }.getOrNull()?.let { putLatest(byProc, it) }
                    }
                }
            }
        }
        return byProc.values.sortedByDescending { it.optLong("updatedAt") }
    }

    private fun readCredentialJson(): String? {
        // 1. Provider 写入模块私有目录的副本（同进程可读）
        runCatching {
            val f = File(filesDir, "mqtt-owner.json")
            if (f.canRead()) {
                val text = f.readText(Charsets.UTF_8)
                if (isCredential(text)) return text
            }
        }
        // 2. Download 直读（需要所有文件访问权限；绕开 MediaStore 跨包隔离）
        if (Environment.isExternalStorageManager()) {
            runCatching {
                val dir = downloadDir()
                listOf("xpeng-mqtt-owner.json", "mqtt-owner.json").forEach { name ->
                    val f = File(dir, name)
                    if (f.canRead()) {
                        val text = f.readText(Charsets.UTF_8)
                        if (isCredential(text)) return text
                    }
                }
                dir.listFiles { f ->
                    f.isFile && f.name.endsWith(".json") &&
                        (f.name.startsWith("xpeng-mqtt-owner") || f.name.startsWith("mqtt-owner"))
                }?.sortedByDescending { it.lastModified() }?.forEach { f ->
                    if (f.canRead()) {
                        val text = f.readText(Charsets.UTF_8)
                        if (isCredential(text)) return text
                    }
                }
            }
        }
        // 3. MediaStore 查询兼容旧路径
        runCatching {
            val col = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            listOf("xpeng-mqtt-owner.json", "mqtt-owner.json").forEach { name ->
                contentResolver.query(
                    col,
                    arrayOf(MediaStore.Downloads._ID),
                    "${MediaStore.Downloads.DISPLAY_NAME}=?",
                    arrayOf(name),
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val uri = Uri.withAppendedPath(col, c.getLong(0).toString())
                        val text = contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        if (isCredential(text)) return text
                    }
                }
            }
        }
        return null
    }

    private fun openAllFilesSettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
            )
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                .onFailure { statusView.text = "无法打开设置：${it.message}" }
        }
    }

    private fun launchPackage(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            statusView.text = "未找到 $pkg，请先安装。"
            return
        }
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { statusView.text = "启动失败：${it.message}" }
    }
}
