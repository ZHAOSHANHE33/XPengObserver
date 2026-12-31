package com.zhaoshanhe.xpengobserver.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField as CouiTextField
import com.zhaoshanhe.xpengobserver.BuildConfig
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.data.LinkState
import com.zhaoshanhe.xpengobserver.data.PassiveCredentials
import com.zhaoshanhe.xpengobserver.data.linkStateText
import com.zhaoshanhe.xpengobserver.data.linkStateExtra

/** 设置页：旁听连接 / 外观（壁纸取色）/ 诊断。 */
@Composable
fun SettingsScreen() {
    val themeMode by CarRepository.settings.themeMode.collectAsState()
    val dynamicColor by CarRepository.settings.dynamicColor.collectAsState()
    val colorStyle by CarRepository.settings.colorStyle.collectAsState()
    val debugLog by CarRepository.settings.debugLog.collectAsState()
    val liveUpdate by CarRepository.settings.liveUpdate.collectAsState()
    val keepAlive by CarRepository.settings.keepAlive.collectAsState()
    val manualVin by CarRepository.settings.manualVin.collectAsState()
    val vin by CarRepository.vin.collectAsState()
    val uid by CarRepository.uid.collectAsState()
    val link by CarRepository.link.collectAsState()
    val reconnects by CarRepository.reconnects.collectAsState()
    val linkLines by CarRepository.settings.linkLines.collectAsState()

    var vinDialog by remember { mutableStateOf(false) }
    var logExpanded by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    LazyColumn(modifier = Modifier.fillMaxWidth()) {
        item {
            Group(title = "连接") {
                Item(
                    title = { Text(text = "旁听链路", kind = CouiTextKind.ItemTitle) },
                    // 长文案（如凭据失效提示）放 summary 全宽换行；trailing 只放短值，
                    // 否则会把左侧标题挤成一字一行。
                    summary = {
                        val extra = linkStateExtra(link)
                        Text(
                            text = if (link is LinkState.Offline) "${linkStateText(link)} · $extra"
                            else linkStateText(link),
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                    trailing = {
                        val cur = link
                        Text(
                            text = when (cur) {
                                is LinkState.Online -> if (cur.rttMs > 0) "${cur.rttMs}ms" else "—"
                                is LinkState.Connecting -> "…"
                                is LinkState.Offline -> "离线"
                            },
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "车辆识别码", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(
                            text = if (manualVin.isNotEmpty()) "手动指定：${manualVin.take(6)}…" 
                            else if (vin.length >= 17) "桥自举：${vin.take(6)}…（尾号 ${vin.substring(12)}）"
                            else "等待首条下行自举，或手动指定",
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                    onClick = { vinDialog = true },
                    trailing = { Text(text = "修改 ›", kind = CouiTextKind.ItemValue) },
                )
                Divider()
                Item(
                    title = { Text(text = "凭据来源", kind = CouiTextKind.ItemTitle) },
                    // UID 并进 summary，避免 trailing 长值挤压左侧文字换行爆版
                    summary = {
                        Text(
                            text = "XPengLsposedBridge · 官方 App 只读旁路 · UID $uid",
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                )
            }
        }

        item {
            Group(title = "外观") {
                Item(
                    title = { Text(text = "主题", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "深浅色跟随系统或强制指定", kind = CouiTextKind.ItemSummary) },
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SegmentedControl(
                        modifier = Modifier.fillMaxWidth(),
                        labels = listOf("跟随系统", "浅色", "深色"),
                        selectedIndex = themeMode,
                        onSelected = { CarRepository.settings.setThemeMode(it) },
                    )
                }
                Item(
                    title = { Text(text = "随壁纸取色", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "Material You 动态色；关闭后回落 COUI 凝光蓝白", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Switch(checked = dynamicColor, onCheckedChange = { CarRepository.settings.setDynamicColor(it) })
                    },
                )
                // 取色风格四档：只有非「跟随系统」档才由本应用以壁纸主色为种子派生
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SegmentedControl(
                        modifier = Modifier.fillMaxWidth(),
                        labels = ColorStyleLabels,
                        selectedIndex = colorStyle,
                        onSelected = { CarRepository.settings.setColorStyle(it) },
                    )
                }
                Item(
                    title = { Text(text = "取色风格", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(
                            text = when (colorStyle) {
                                1 -> "表现：壁纸色系大胆展开，界面色块更明显"
                                2 -> "鲜艳：高饱和派生，取色观感最强"
                                3 -> "保真：尽量贴近壁纸原色相"
                                else -> "跟随系统：Android 原生派生，最克制（默认）"
                            },
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                )
            }
        }

        item {
            Group(title = "通知", footer = "充电 Live Updates 需要「实时通知」权限，进程被杀时胶囊停留在最后一帧；后台保持产生一条常驻通知，属前台服务的正常开销") {
                Item(
                    title = { Text(text = "后台保持连接", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "前台服务常驻，App 进后台不再被冻结，旁听链路持续在线", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Switch(
                            checked = keepAlive,
                            onCheckedChange = { on ->
                                CarRepository.settings.setKeepAlive(on)
                                val intent = android.content.Intent(context, com.zhaoshanhe.xpengobserver.KeepAliveService::class.java)
                                if (on) {
                                    // 平台拒绝（targetSdk 37 对 dataSync 的新限制等）时静默放弃，不闪退
                                    runCatching {
                                        androidx.core.content.ContextCompat.startForegroundService(context, intent)
                                    }
                                } else {
                                    runCatching { context.stopService(intent) }
                                }
                            },
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "充电 Live Updates", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "充电时在状态栏与锁屏显示实时进度胶囊", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Switch(checked = liveUpdate, onCheckedChange = { CarRepository.settings.setLiveUpdate(it) })
                    },
                )
            }
        }

        item {
            Group(title = "诊断", footer = "调试日志只保留最近 200 行，仅存内存") {
                Item(
                    title = { Text(text = "调试日志", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "记录桥读取与 MQTT 链路事件", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Switch(checked = debugLog, onCheckedChange = { CarRepository.settings.setDebugLog(it) })
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "重连次数", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "本次进程内的 MQTT 重连计数", kind = CouiTextKind.ItemSummary) },
                    trailing = { Text(text = reconnects.toString(), kind = CouiTextKind.ItemValue) },
                )
            }
        }

        item {
            if (linkLines.isNotEmpty()) {
                Group(title = "诊断日志", footer = "仅存内存，最多 200 行；展开后可清空") {
                    Item(
                        title = { Text(text = "最近日志 · ${linkLines.size} 条", kind = CouiTextKind.ItemTitle) },
                        summary = {
                            Text(
                                text = if (logExpanded) "点击收起" else "点击展开最近 ${minOf(linkLines.size, 15)} 条",
                                kind = CouiTextKind.ItemSummary,
                            )
                        },
                        onClick = { logExpanded = !logExpanded },
                        trailing = { Text(text = if (logExpanded) "收起 ‹" else "展开 ›", kind = CouiTextKind.ItemValue) },
                    )
                    if (logExpanded) {
                        linkLines.takeLast(15).forEach { line ->
                            Divider()
                            Item(
                                title = { Text(text = line, kind = CouiTextKind.ItemValue) },
                            )
                        }
                        Divider()
                        CouiButton(
                            onClick = { CarRepository.settings.clearLog() },
                            style = CouiButtonStyle.Transparent,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(text = "清空日志", kind = CouiTextKind.Button)
                        }
                    }
                }
            }
            Group(title = "关于", footer = "我的小鹏 ${BuildConfig.VERSION_NAME} · 仅旁听只读，不含任何车控指令 · 非官方项目，与小鹏汽车无关") {
                Item(
                    title = { Text(text = "关于本应用", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "Jetpack Compose + COUI-Kit（ColorOS 凝光视效）", kind = CouiTextKind.ItemSummary) },
                )
            }
        }
    }

    if (vinDialog) {
        var draft by remember { mutableStateOf(manualVin) }
        AlertDialog(
            onDismissRequest = { vinDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { M3Text("车辆识别码") },
            text = {
                Column {
                    M3Text(
                        "17 位 VIN（自动去 I/O/Q 校验）。留空则跟随桥自举。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CouiTextField(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        value = draft,
                        onValueChange = { draft = it.uppercase() },
                        placeholder = "例如 L1N***********001",
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val normalized = normalizeVin(draft)
                    CarRepository.settings.setManualVin(normalized ?: "")
                    vinDialog = false
                }) { M3Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { vinDialog = false }) { M3Text("取消") }
            },
        )
    }
}
