package com.zhaoshanhe.xpengobserver.ui

import org.json.JSONObject

/**
 * 车辆状态 UI 派生模型：从合并后的 JSON 提取界面需要的字段，全部按可缺省处理。
 *
 * 字段名照抄服务端（与小鹏友 `packages/protocol` 的 vehicles.ts 一致）；
 * 「充电中」判据用 `time_to_complete_charge_min > 0`（charging_state 取值语义未实证，
 * 小鹏友实测后同样不用它下结论）。
 */
data class CarStatusUi(
    val soc: Int?,
    val rangeKm: Int?,
    val totalMileageKm: Double?,
    val isCharging: Boolean,
    val chargeMinutesLeft: Long?,
    val fastPort: Int?,
    val slowPort: Int?,
    val keepWarm: Int?,
    val reserveCharge: String?,
    val lockSt: Int?,
    val trunkAjar: Int?,
    val windowFl: Int?,
    val windowFr: Int?,
    val windowRl: Int?,
    val windowRr: Int?,
    val shadePercent: Int?,
    val tpmsPressure: List<Double?>,
    val tpmsWarn: List<Int?>,
    val coordValid: Int?,
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Double?,
    val headingAngle: Double?,
    val powerState: Int?,
    val statsCompleteTime: Long?,
    val statsKwh: Double?,
    val statsMinutes: Long?,
    val statsAddedKm: Double?,
)

private fun JSONObject?.obj(key: String): JSONObject? = this?.optJSONObject(key)

private fun JSONObject?.int(key: String): Int? =
    if (this == null || isNull(key) || !has(key)) null else optInt(key)

private fun JSONObject?.lng(key: String): Long? =
    if (this == null || isNull(key) || !has(key)) null else optLong(key)

private fun JSONObject?.dbl(key: String): Double? =
    if (this == null || isNull(key) || !has(key)) null else optDouble(key)

private fun JSONObject?.str(key: String): String? =
    if (this == null || isNull(key) || !has(key)) null else optString(key)

private fun JSONObject.instantObj(): JSONObject? = optJSONObject("instant")

fun toStatusUi(json: JSONObject?): CarStatusUi? {
    if (json == null) return null
    val instant = json.instantObj()
    if (instant == null) return null
    val door = instant.obj("door")
    val charge = instant.obj("charge")
    val odometer = instant.obj("odometer")
    val tpms = instant.obj("tpms")
    val window = instant.obj("window")
    val drive = json.obj("interval").obj("drive")
    val stats = instant.obj("chargeStatistics")
    val power = instant.obj("power")
    val chargeMinLeft = charge.lng("time_to_complete_charge_min")
    val fl = window.int("front_left_window_position")
    val fr = window.int("front_right_window_position")
    val rl = window.int("rear_left_window_position")
    val rr = window.int("rear_right_window_position")
    return CarStatusUi(
        soc = charge.int("battery_soc"),
        rangeKm = odometer.int("avalible_driving_distance"),
        totalMileageKm = odometer.dbl("total_mileage"),
        isCharging = (chargeMinLeft ?: 0) > 0,
        chargeMinutesLeft = chargeMinLeft,
        fastPort = charge.int("fast_charge_port_status"),
        slowPort = charge.int("slow_charge_port_status"),
        keepWarm = charge.int("battery_keep_warm_status"),
        reserveCharge = charge.str("reserve_charge_start_time"),
        lockSt = door.int("driver_door_lock_st"),
        trunkAjar = door.int("trunk_ajar_st"),
        windowFl = fl, windowFr = fr, windowRl = rl, windowRr = rr,
        shadePercent = window.int("sky_sun_shade_position"),
        tpmsPressure = listOf(
            tpms.dbl("tpms_pressure_fl"), tpms.dbl("tpms_pressure_fr"),
            tpms.dbl("tpms_pressure_rl"), tpms.dbl("tpms_pressure_rr"),
        ),
        tpmsWarn = listOf(
            tpms.int("tpms_pressure_fl_warn"), tpms.int("tpms_pressure_fr_warn"),
            tpms.int("tpms_pressure_rl_warn"), tpms.int("tpms_pressure_rr_warn"),
        ),
        coordValid = drive.int("coordValid"),
        latitude = drive.dbl("latitude"),
        longitude = drive.dbl("longitude"),
        speedKmh = drive.dbl("speed"),
        headingAngle = drive.dbl("angle"),
        powerState = power.int("car_power_state"),
        statsCompleteTime = stats.lng("completeTime"),
        statsKwh = stats.dbl("usageElectricity"),
        statsMinutes = stats.lng("chargeTime")?.let { it / 60_000 },
        statsAddedKm = stats.dbl("addedRange"),
    )
}

/** VIN 只做格式校验（17 位、去 I/O/Q），与小鹏友 normalizeVin 一致。 */
fun normalizeVin(raw: String): String? {
    val vin = raw.trim().uppercase()
    val re = Regex("^[A-HJ-NPR-Z0-9]{17}$")
    return if (re.matches(vin)) vin else null
}
