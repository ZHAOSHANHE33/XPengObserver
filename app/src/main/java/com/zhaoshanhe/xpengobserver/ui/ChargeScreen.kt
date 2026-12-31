package com.zhaoshanhe.xpengobserver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.zhaoshanhe.xpengobserver.data.CarRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 充电页：充电口状态 + 只读充电上限 + 折叠式充电统计与记录（对齐上游交互）。 */
@Composable
fun ChargeScreen() {
    val statusJson by CarRepository.status.collectAsState()
    val ui = toStatusUi(statusJson)
    val history by CarRepository.chargeHistoryFlow.collectAsState()
    var statsExpanded by remember { mutableStateOf(false) }
    var showAllRecords by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Group(
                title = "充电状态",
                footer = "旁听模式为只读展示，充电上限由车主端设置",
            ) {
                Item(
                    title = { Text(text = "快充口", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "直流充电", kind = CouiTextKind.ItemSummary) },
                    trailing = { Text(text = portText(ui?.fastPort), kind = CouiTextKind.ItemValue) },
                )
                Divider()
                Item(
                    title = { Text(text = "慢充口", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "交流充电", kind = CouiTextKind.ItemSummary) },
                    trailing = { Text(text = portText(ui?.slowPort), kind = CouiTextKind.ItemValue) },
                )
                Divider()
                Item(
                    title = { Text(text = "预计充满", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "基于当前充电功率估算", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        val m = ui?.chargeMinutesLeft
                        Text(
                            text = if (m != null && m > 0) "${m / 60}:${"%02d".format(m % 60)} 后" else "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "电池保温", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "保温状态", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Text(
                            text = ui?.keepWarm?.let { if (it == 0) "待机" else "保温中" } ?: "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                // 只读上限：不可交互的分段控件会诱导用户点击，降级为普通 Item（走查建议）
                Item(
                    title = { Text(text = "充电上限", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "仅旁听展示，修改请在车主端进行", kind = CouiTextKind.ItemSummary) },
                    trailing = { Text(text = "车主端设置", kind = CouiTextKind.ItemValue) },
                )
            }
        }

        item {
            Group(title = "上次充电统计") {
                if (ui?.statsKwh == null) {
                    // 未观测到充电时整组降级为一行占位，避免四格「—」像坏了（走查建议）
                    Item(
                        title = { Text(text = "尚未观测到充电事件", kind = CouiTextKind.ItemTitle) },
                        summary = { Text(text = "插枪充电后车端会自动回传，这里实时更新", kind = CouiTextKind.ItemSummary) },
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        StatCell("用电量 kWh", ui?.statsKwh?.let { "%.1f".format(Locale.US, it) } ?: "—")
                        StatCell("充电时长", ui?.statsMinutes?.let { formatDuration(it.toDouble()) } ?: "—")
                        StatCell("增加续航 km", ui?.statsAddedKm?.let { "+%.0f".format(Locale.US, it) } ?: "—")
                        StatCell("完成时间", ui?.statsCompleteTime?.takeIf { it > 0 }
                            ?.let { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(it)) } ?: "—")
                    }
                }
            }
        }

        item {
            // 历史整体统计折叠收纳进「充电记录」组（与上游 sheet 交互一致：默认收起）。
            Group(
                title = "充电记录 · 共 ${history.size} 次",
                footer = "车端只回传最近一次充电，本应用在旁听期间自动累积（最多 300 条），历史无法从云端回补",
            ) {
                Item(
                    title = { Text(text = "充电记录与整体统计", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(
                            text = when {
                                history.isEmpty() -> "暂无记录，旁听期间自动累积，完成一次充电后点亮"
                                statsExpanded -> "点击收起"
                                else -> {
                                    val totalKwh = history.sumOf { it.usageKwh }
                                    val totalMin = history.sumOf { it.chargeMinutes }
                                    "累计 %.1f kWh · 累计充电 %s · 点击展开".format(
                                        Locale.US, totalKwh, formatDuration(totalMin.toDouble()),
                                    )
                                }
                            },
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                    onClick = { statsExpanded = !statsExpanded },
                    trailing = {
                        if (history.isNotEmpty()) {
                            Text(text = if (statsExpanded) "收起 ‹" else "展开 ›", kind = CouiTextKind.ItemValue)
                        }
                    },
                )
                if (statsExpanded && history.isNotEmpty()) {
                    // —— 整体统计网格 ——
                    val n = history.size
                    val totalKwh = history.sumOf { it.usageKwh }
                    val totalMin = history.sumOf { it.chargeMinutes }
                    val totalKm = history.sumOf { it.addedRangeKm }
                    val maxKwh = history.maxOf { it.usageKwh }
                    val grid = listOf(
                        "充电次数" to "$n 次",
                        "累计用电量" to "%.1f kWh".format(Locale.US, totalKwh),
                        "累计充电时长" to formatDuration(totalMin.toDouble()),
                        "累计增加续航" to "+%.0f km".format(Locale.US, totalKm),
                        "平均每次电量" to "%.1f kWh".format(Locale.US, totalKwh / n),
                        "平均每次时长" to formatDuration(totalMin.toDouble() / n),
                        "平均增加续航" to "+%.0f km".format(Locale.US, totalKm / n),
                        "单次最大电量" to "%.1f kWh".format(Locale.US, maxKwh),
                    )
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        grid.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                pair.forEach { (label, value) -> StatCell(label, value) }
                                if (pair.size == 1) StatCell("", "")
                            }
                        }
                    }
                    Divider()
                    // —— 充电记录列表（上游同款卡片：日期 + 右侧 kWh）——
                    // 默认只铺最近 20 条，长列表扫读效率差（走查建议）；点「查看全部」再全量展开。
                    val shown = if (showAllRecords) history else history.take(20)
                    shown.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        Item(
                            title = {
                                Text(
                                    text = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(r.completeTime)),
                                    kind = CouiTextKind.ItemTitle,
                                )
                            },
                            summary = {
                                Text(
                                    text = "时长 ${formatDuration(r.chargeMinutes.toDouble())} · 增加续航 +%.0f km".format(Locale.US, r.addedRangeKm),
                                    kind = CouiTextKind.ItemSummary,
                                )
                            },
                            trailing = {
                                Text(
                                    text = "%.1f kWh".format(Locale.US, r.usageKwh),
                                    kind = CouiTextKind.ItemValue,
                                )
                            },
                        )
                    }
                    if (!showAllRecords && history.size > 20) {
                        Divider()
                        Item(
                            title = { Text(text = "查看全部 ${history.size} 条", kind = CouiTextKind.ItemTitle) },
                            onClick = { showAllRecords = true },
                            trailing = { Text(text = "展开 ›", kind = CouiTextKind.ItemValue) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun portText(value: Int?): String = when (value) {
    null -> "—"
    0 -> "已关闭"
    else -> "已打开"
}

/** 时长格式化：不足 1 小时显示「X 分钟」，超过则「X 小时 Y 分」（与上游一致）。 */
private fun formatDuration(minutes: Double): String {
    if (!minutes.isFinite() || minutes <= 0) return "—"
    val m = minutes.toLong()
    if (m < 60) return "$m 分钟"
    val h = m / 60
    val rest = m % 60
    return if (rest > 0) "$h 小时 $rest 分" else "$h 小时"
}

@Composable
private fun StatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        M3Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        M3Text(text = label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
