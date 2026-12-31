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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.zhaoshanhe.xpengobserver.data.CarRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 充电页：充电口状态 + 只读充电上限 + 上次充电统计 + 本地充电历史。 */
@Composable
fun ChargeScreen() {
    val statusJson by CarRepository.status.collectAsState()
    val ui = toStatusUi(statusJson)
    val history by CarRepository.chargeHistoryFlow.collectAsState()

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
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SegmentedControl(
                        modifier = Modifier.fillMaxWidth(),
                        labels = listOf("80%", "90%", "100%"),
                        selectedIndex = 2,
                        onSelected = { },
                        enabled = false,
                    )
                }
            }
        }

        item {
            // 整体统计：对本地全部充电记录做汇总（次数 / 累计 / 平均 / 单次峰值）。
            Group(
                title = "整体统计",
                footer = "全部记录汇总；仅统计本应用旁听期间观测到的充电，车端只保留最近一次，历史无法从云端回补",
            ) {
                if (history.isEmpty()) {
                    Item(
                        title = { Text(text = "暂无数据", kind = CouiTextKind.ItemTitle) },
                        summary = { Text(text = "记录到第一次完整充电后自动生成", kind = CouiTextKind.ItemSummary) },
                    )
                } else {
                    val n = history.size
                    val totalKwh = history.sumOf { it.usageKwh }
                    val totalMin = history.sumOf { it.chargeMinutes }
                    val totalKm = history.sumOf { it.addedRangeKm }
                    val maxKwh = history.maxOf { it.usageKwh }
                    val grid = listOf(
                        "充电次数" to "$n 次",
                        "累计用电量" to "%.1f kWh".format(Locale.US, totalKwh),
                        "累计充电时长" to "$totalMin 分钟",
                        "累计增加续航" to "+%.0f km".format(Locale.US, totalKm),
                        "平均每次电量" to "%.1f kWh".format(Locale.US, totalKwh / n),
                        "平均每次时长" to "%.0f 分钟".format(Locale.US, totalMin.toDouble() / n),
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
                }
            }
        }

        item {
            Group(title = "上次充电统计") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    StatCell("用电量 kWh", ui?.statsKwh?.let { "%.1f".format(Locale.US, it) } ?: "—")
                    StatCell("充电时长", ui?.statsMinutes?.let { "$it min" } ?: "—")
                    StatCell("增加续航 km", ui?.statsAddedKm?.let { "+%.0f".format(Locale.US, it) } ?: "—")
                    StatCell("完成时间", ui?.statsCompleteTime?.takeIf { it > 0 }
                        ?.let { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(it)) } ?: "—")
                }
            }
        }

        item {
            Group(
                title = "充电记录（本机）",
                footer = "车端只回传最近一次充电，本应用在旁听期间自动累积历史",
            ) {
                val records = history.take(5)
                if (records.isEmpty()) {
                    Item(
                        title = { Text(text = "暂无记录", kind = CouiTextKind.ItemTitle) },
                        summary = { Text(text = "旁听期间车端完成一次充电后会自动记录", kind = CouiTextKind.ItemSummary) },
                    )
                } else {
                    records.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        Item(
                            title = {
                                Text(text = 
                                    SimpleDateFormat("MM 月 dd 日 HH:mm", Locale.getDefault()).format(Date(r.completeTime)),
                                    kind = CouiTextKind.ItemTitle,
                                )
                            },
                            summary = {
                                Text(text = 
                                    "%.1f kWh · %d min · +%.0f km".format(Locale.US, r.usageKwh, r.chargeMinutes, r.addedRangeKm),
                                    kind = CouiTextKind.ItemSummary,
                                )
                            },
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
