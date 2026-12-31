package com.zhaoshanhe.xpengobserver.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.data.LinkState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 车况页：凝光能量卡 + 车身状态 + 定位与遥测，全部只读。 */
@Composable
fun VehicleScreen(onRefresh: () -> Unit) {
    val statusJson by CarRepository.status.collectAsState()
    val statusAt by CarRepository.statusAt.collectAsState()
    val link by CarRepository.link.collectAsState()
    val vin by CarRepository.vin.collectAsState()
    val ui = toStatusUi(statusJson)

    LazyColumn(modifier = Modifier.fillMaxSize(), userScrollEnabled = true) {
        item {
            EnergyCard(ui)
        }

        item {
            Group(
                title = "车身状态",
                headerActions = {
                    CouiButton(
                        onClick = onRefresh,
                        style = CouiButtonStyle.Transparent,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(text = "刷新", kind = CouiTextKind.Button)
                    }
                },
            ) {
                Item(
                    title = { Text(text = "中控锁", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "整车锁止状态", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        val lock = ui?.lockSt
                        Text(text = 
                            text = when (lock) {
                                1 -> "已锁止"
                                0 -> "已解锁"
                                null -> if (link is LinkState.Online) "—" else "未同步"
                                else -> "未知($lock)"
                            },
                            kind = CouiTextKind.ItemValue,
                            color = if (lock == 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "四门车窗", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        val w = ui
                        val text = if (w == null || w.windowFl == null) "—" else
                            "前 ${w.windowFl} / ${w.windowFr} · 后 ${w.windowRl} / ${w.windowRr}"
                        Text(text = text, kind = CouiTextKind.ItemSummary)
                    },
                    trailing = {
                        Text(text = windowOverallText(ui), kind = CouiTextKind.ItemValue)
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "尾门", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "后备箱启闭", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Text(text = 
                            text = ui?.trunkAjar?.let { if (it == 1) "已开启" else "已关闭" } ?: "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "遮阳帘", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "天幕遮阳帘位置（%）", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Text(text = 
                            text = ui?.shadePercent?.let { "$it%" } ?: "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
            }
        }

        item {
            Group(
                title = "胎压监测",
                footer = "单位 bar；告警位由车端 tpms *_warn 提供",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val names = listOf("左前", "右前", "左后", "右后")
                    val u = ui
                    repeat(4) { i ->
                        val p = u?.tpmsPressure?.getOrNull(i)
                        val warn = u?.tpmsWarn?.getOrNull(i) == 1
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer)
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            M3Text(
                                text = p?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            M3Text(
                                text = names[i],
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item {
            Group(title = "定位与遥测") {
                Item(
                    title = { Text(text = "定位（GCJ-02）", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        val c = ui
                        val text = if (c?.latitude != null && c.longitude != null)
                            "%.4f, %.4f".format(Locale.US, c.latitude, c.longitude) else "—"
                        Text(text = text, kind = CouiTextKind.ItemSummary)
                    },
                    trailing = {
                        Text(text = 
                            text = when (ui?.coordValid) {
                                1 -> "有效"
                                0 -> "无效"
                                null -> "—"
                                else -> "未知"
                            },
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "车速 · 航向角", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "行驶遥测", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Text(text = 
                            text = buildString {
                                ui?.speedKmh?.let { append("%.0f km/h".format(Locale.US, it)) } ?: append("—")
                                ui?.headingAngle?.let { append(" · %.0f°".format(Locale.US, it)) }
                            },
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "电源状态", kind = CouiTextKind.ItemTitle) },
                    summary = { Text(text = "车机电源", kind = CouiTextKind.ItemSummary) },
                    trailing = {
                        Text(text = 
                            text = ui?.powerState?.let { if (it == 1) "上电" else "下电" } ?: "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
            }
        }

        item {
            Group(title = "旁听车辆") {
                Item(
                    title = { Text(text = "车辆识别码", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(text = 
                            text = if (vin.length >= 17) "尾号 ${vin.substring(12)}" else "等待首条下行自举",
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                    trailing = {
                        Text(text = 
                            text = if (statusAt > 0)
                                "更新于 " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(statusAt))
                            else "—",
                            kind = CouiTextKind.ItemValue,
                        )
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun windowOverallText(ui: CarStatusUi?): String {
    val w = ui ?: return "—"
    val positions = listOfNotNull(w.windowFl, w.windowFr, w.windowRl, w.windowRr)
    if (positions.size < 4) return "—"
    return if (positions.all { it == 0 }) "全部关闭" else "部分开启"
}

/** 凝光能量卡：大读数续航 + 电量轨 + 充电状态 + 三列指标。 */
@Composable
private fun EnergyCard(ui: CarStatusUi?) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    val range = ui?.rangeKm
                    M3Text(
                        text = range?.toString() ?: "—",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(6.dp))
                    M3Text(
                        text = "km",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    val soc = ui?.soc
                    M3Text(
                        text = soc?.let { "电量 $it%" } ?: "电量 —",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(Modifier.height(12.dp))
                val socFraction = ((ui?.soc ?: 0) / 100f).coerceIn(0f, 1f)
                if (Build.VERSION.SDK_INT >= 33) {
                    ProgressBar(
                        modifier = Modifier.fillMaxWidth(),
                        progress = socFraction,
                        playing = ui?.isCharging == true,
                        showConicLight = CouiTheme.isDark,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { socFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .width(8.dp)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (ui?.isCharging == true) PositiveGreen else MaterialTheme.colorScheme.outlineVariant),
                    )
                    Spacer(Modifier.width(6.dp))
                    M3Text(
                        text = when {
                            ui?.isCharging == true -> {
                                val m = ui.chargeMinutesLeft ?: 0
                                if (m > 0) "充电中 · 预计 ${m / 60}小时${m % 60}分充满" else "充电中"
                            }
                            ui?.soc != null -> "未充电"
                            else -> "等待状态数据"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Divider(startIndent = 0.dp, endIndent = 0.dp)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    MetricCell("剩余续航 km", ui?.rangeKm?.toString() ?: "—", Modifier.weight(1f))
                    MetricCell("电量", ui?.soc?.let { "$it%" } ?: "—", Modifier.weight(1f))
                    MetricCell(
                        "总里程 km",
                        ui?.totalMileageKm?.let { String.format(Locale.US, "%,d", it.toLong()) } ?: "—",
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        M3Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        M3Text(text = label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val PositiveGreen = androidx.compose.ui.graphics.Color(0xFF00BD13)
