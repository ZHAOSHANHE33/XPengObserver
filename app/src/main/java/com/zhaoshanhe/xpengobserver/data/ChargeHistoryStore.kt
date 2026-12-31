package com.zhaoshanhe.xpengobserver.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 本地充电历史：车端 `chargeStatistics` 只保留「最近一次」，这里在每次状态刷新时
 * 把新出现的一条快照落盘，形成本地历史（与官方 App 的充电记录无关，仅本应用可见）。
 * 去重指纹 = completeTime + 用电量 + 时长 + 续航（与上游一致，防同一次充电重复落盘）。
 */
class ChargeHistoryStore(context: Context) {

    data class Record(
        val completeTime: Long,
        val usageKwh: Double,
        val chargeMinutes: Long,
        val addedRangeKm: Double,
    )

    private val file = File(context.filesDir, "charge_history.json")
    private val records = mutableListOf<Record>()

    init {
        load()
    }

    @Synchronized
    private fun load() {
        records.clear()
        try {
            if (!file.exists()) return
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                records += Record(
                    completeTime = o.getLong("t"),
                    usageKwh = o.getDouble("kwh"),
                    chargeMinutes = o.getLong("min"),
                    addedRangeKm = o.getDouble("km"),
                )
            }
            records.sortByDescending { it.completeTime }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun save() {
        try {
            val arr = JSONArray()
            for (r in records.take(300)) {
                arr.put(
                    JSONObject()
                        .put("t", r.completeTime)
                        .put("kwh", r.usageKwh)
                        .put("min", r.chargeMinutes)
                        .put("km", r.addedRangeKm),
                )
            }
            file.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    /** 检查最新 chargeStatistics 是否是新的一条；是则落盘并返回 true。 */
    @Synchronized
    fun observe(completeTime: Long, usageKwh: Double, chargeMinutes: Long, addedRangeKm: Double): Boolean {
        if (completeTime <= 0 || usageKwh <= 0.0) return false
        if (records.any {
                it.completeTime == completeTime &&
                    it.chargeMinutes == chargeMinutes &&
                    it.addedRangeKm == addedRangeKm
            }
        ) return false
        records += Record(completeTime, usageKwh, chargeMinutes, addedRangeKm)
        records.sortByDescending { it.completeTime }
        save()
        return true
    }

    @Synchronized
    fun all(): List<Record> = records.toList()

    @Synchronized
    fun clear() {
        records.clear()
        save()
    }
}
