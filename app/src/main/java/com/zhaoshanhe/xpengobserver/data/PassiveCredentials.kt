package com.zhaoshanhe.xpengobserver.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject

/**
 * 旁听凭据（LSPosed 桥导出的官方 App MQTT 账号）。
 *
 * 本应用绝不发起 smsLogin / token refresh / createMqttAccount——
 * 凭据全部来自 XPengLsposedBridge 的 ContentProvider，断连时重读即可无缝恢复。
 */
data class MqttAccount(
    val clientId: String,
    val username: String,
    val password: String,
    val serverSsl: String,
    val vin: String,
)

/** 从桥 ContentProvider 读取并校验凭据；任何异常都返回 null。 */
object PassiveCredentials {

    const val PROVIDER_AUTHORITY = "com.zhaoshanhe.xpeng.mqttbridge.provider"
    const val ACTION_CREDENTIAL = "com.logiconsole.xpcarinfo.action.MQTT_CREDENTIAL"

    @SuppressLint("Recycle")
    fun read(context: Context): MqttAccount? {
        return try {
            val uri = Uri.parse("content://$PROVIDER_AUTHORITY")
            val out: Bundle = context.contentResolver.call(uri, "get", null, Bundle()) ?: return null
            val json = out.getString("json") ?: return null
            parse(json)
        } catch (_: Exception) {
            null
        }
    }

    fun parse(json: String): MqttAccount? {
        return try {
            val obj = JSONObject(json)
            val clientId = obj.optString("clientId", "")
            val username = obj.optString("username", clientId)
            val password = obj.optString("password", "")
            val serverSsl = obj.optString("serverSsl", "iot-app.xiaopeng.com:8883")
            val vin = obj.optString("vin", "")
            val uid = clientId.split(":").getOrNull(2)?.toIntOrNull() ?: 0
            if (!clientId.startsWith("xmart:app:") || password.isEmpty() || uid <= 0) return null
            MqttAccount(
                clientId = clientId,
                username = username,
                password = password,
                serverSsl = serverSsl,
                vin = if (vin.length >= 17) vin.substring(0, 17) else "",
            )
        } catch (_: Exception) {
            null
        }
    }
}

val MqttAccount.uid: Int
    get() = clientId.split(":").getOrNull(2)?.toIntOrNull() ?: 0

val MqttAccount.deviceId: String
    get() = clientId.split(":").lastOrNull() ?: ""

/**
 * 派生 clientId：官方 App / 小鹏友 / 本应用三方各用独立后缀，broker 视为不同会话，
 * 互不踢线。这是旁听共存的唯一关键点。
 */
fun MqttAccount.derivedClientId(): String =
    "$clientId:2.0:V5.19.0:com.zhaoshanhe.xpengobserver:passive"
