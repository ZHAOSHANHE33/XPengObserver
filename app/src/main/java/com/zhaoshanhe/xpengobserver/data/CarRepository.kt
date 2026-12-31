package com.zhaoshanhe.xpengobserver.data

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import com.zhaoshanhe.xpengobserver.KeepAliveService
import com.zhaoshanhe.xpengobserver.net.MqttClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** MQTT 链路状态。 */
sealed interface LinkState {
    data object Connecting : LinkState
    data class Online(val host: String, val rttMs: Long) : LinkState
    data class Offline(val reason: String) : LinkState
}

/**
 * 旁听只读链路仓库：桥凭据 → 独立 MQTT 会话 → 账号级主题订阅 → 状态合并。
 *
 * 与小鹏友完全相同的共存约定：
 * - 派生 clientId（`:com.zhaoshanhe.xpengobserver:passive` 后缀），不与官方 App / 小鹏友互踢；
 * - 绝不 createMqttAccount / smsLogin / token refresh；
 * - 断线退避重连，每次重连前重读桥凭据（凭据新鲜度由桥维护）；
 * - 订阅按账号（`Xmart/Msg/User/<uid>`），下行逐条做 vin 判定防串车。
 */
object CarRepository {

    private const val TAG = "XpengObserver"
    private const val UPLINK_PREFIX = "Xmart/Send/User/"
    private const val RECONNECT_MIN_MS = 5_000L
    private const val RECONNECT_MAX_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectJob: Job? = null

    private lateinit var appContext: Context
    /** 上一次观测到的充电状态；null = 尚未观测（不做任何过渡判定）。 */
    private var lastChargingState: Boolean? = null

    lateinit var settings: SettingsStore
        private set
    lateinit var chargeHistory: ChargeHistoryStore
        private set

    private val _link = MutableStateFlow<LinkState>(LinkState.Offline("启动中"))
    val link: StateFlow<LinkState> = _link

    private val _vin = MutableStateFlow("")
    val vin: StateFlow<String> = _vin

    private val _uid = MutableStateFlow(0)
    val uid: StateFlow<Int> = _uid

    /** 合并后的完整车辆状态（instant/interval/digital_vehicle 深合并的 JSONObject）。 */
    private val _status = MutableStateFlow<JSONObject?>(null)
    val status: StateFlow<JSONObject?> = _status

    /** 状态最后更新时间戳；用于「更新于」展示。 */
    private val _statusAt = MutableStateFlow(0L)
    val statusAt: StateFlow<Long> = _statusAt

    private val _reconnects = MutableStateFlow(0)
    val reconnects: StateFlow<Int> = _reconnects

    private val _chargeHistory = MutableStateFlow<List<ChargeHistoryStore.Record>>(emptyList())
    val chargeHistoryFlow: StateFlow<List<ChargeHistoryStore.Record>> = _chargeHistory

    @Volatile private var client: MqttClient? = null
    @Volatile private var uplinkTopic = ""
    @Volatile private var statusQueryAt = 0L

    fun init(context: Context) {
        if (::settings.isInitialized) return
        appContext = context.applicationContext
        settings = SettingsStore(context.applicationContext)
        chargeHistory = ChargeHistoryStore(context.applicationContext)
        _chargeHistory.value = chargeHistory.all()
        registerCredentialReceiver(context.applicationContext)
        startConnectLoop(context.applicationContext)
        // 充电窗口保活：监视状态流，检测到充电 → 拉前台服务；充电结束 → 发完成通知并停服。
        scope.launch { status.collect { watchCharging(it) } }
    }

    /**
     * 充电窗口保活（v1.1.3 设计：无常驻、零开销）。
     * 检测到充电 → 尝试拉起前台服务（复用流体云胶囊通知，后台被系统拒绝时静默降级）；
     * 充电结束 → 发「充电完成」通知（结束时间/充电量/时长/增加续航）并停止服务。
     */
    private fun watchCharging(status: JSONObject?) {
        val ctx = appContext
        if (status == null) return
        val charging = status.optJSONObject("instant")?.optJSONObject("charge")
            ?.optLong("time_to_complete_charge_min", -1L)?.let { it > 0 } ?: false
        val prev = lastChargingState
        if (!settings.chargingKeepAlive.value) {
            if (prev == true) runCatching { ctx.stopService(Intent(ctx, KeepAliveService::class.java)) }
            lastChargingState = null
            return
        }
        if (charging == prev) return
        lastChargingState = charging
        if (charging) {
            settings.log("keep: 检测到充电，尝试拉起充电期保活服务")
            runCatching { ctx.startForegroundService(Intent(ctx, KeepAliveService::class.java)) }
                .onFailure { settings.log("keep: 前台服务被系统拒绝（后台限制），降级为普通胶囊更新") }
        } else {
            settings.log("keep: 充电结束，发送完成通知并停止保活")
            postChargeSummary(ctx, status)
            runCatching { ctx.stopService(Intent(ctx, KeepAliveService::class.java)) }
        }
    }

    /** 充电完成通知：数据来自车端最终 chargeStatistics 帧（结束时间/用电量/时长/增加续航）。 */
    private fun postChargeSummary(ctx: Context, status: JSONObject) {
        val stats = status.optJSONObject("instant")?.optJSONObject("chargeStatistics") ?: return
        val completeTime = stats.optLong("completeTime", 0L)
        val kwh = stats.optDouble("usageElectricity", 0.0)
        val minutes = stats.optLong("chargeTime", 0L) / 60_000
        val km = stats.optDouble("addedRange", 0.0)
        ChargingLiveUpdate.postCompletion(ctx, completeTime, kwh, minutes, km)
    }

    /** 桥广播凭据更新时落盘缓存并唤醒重连（官方 App 轮换凭据后本应用尽快跟进）。 */
    private fun registerCredentialReceiver(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val json = intent.getStringExtra("json")
                if (json != null && json.contains("xmart:app:")) {
                    settings.cacheCredential(json)
                    settings.log("bridge: 凭据广播到达，已缓存并唤醒重连")
                } else {
                    settings.log("bridge: 凭据广播到达（无 json），唤醒重连")
                }
                connectJob?.cancel()
                startConnectLoop(context)
            }
        }
        val filter = IntentFilter(PassiveCredentials.ACTION_CREDENTIAL)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }

    @Synchronized
    private fun startConnectLoop(context: Context) {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch {
            var backoff = RECONNECT_MIN_MS
            var waitingLogged = false
            while (isActive) {
                val account = PassiveCredentials.read(context, settings)
                if (account == null) {
                    if (!waitingLogged) {
                        settings.log("bridge: Provider 与本地缓存均无凭据，等待广播或桥可用")
                        waitingLogged = true
                    }
                    _link.value = LinkState.Offline("等待官方 App 凭据（请打开官方 App 刷新一次车况）")
                    delay(5_000)
                    continue
                }
                waitingLogged = false
                _uid.value = account.uid
                // VIN 优先级：手动指定 > 桥带出 > 已自举缓存
                val manual = settings.manualVin.value
                val effectiveVin = when {
                    manual.length >= 17 -> manual
                    account.vin.length >= 17 -> account.vin
                    else -> _vin.value
                }
                if (effectiveVin.length >= 17) _vin.value = effectiveVin

                val (host, port) = account.serverSsl.split(":").let {
                    (it.getOrNull(0) ?: "iot-app.xiaopeng.com") to (it.getOrNull(1)?.toIntOrNull() ?: 8883)
                }
                uplinkTopic = "$UPLINK_PREFIX${account.uid}"
                _link.value = LinkState.Connecting
                settings.log("mqtt: 连接 $host:$port uid=${account.uid} vin=${_vin.value.take(6)}…")

                val disconnected = kotlinx.coroutines.CompletableDeferred<String>()
                val mqtt = MqttClient(
                    host = host,
                    port = port,
                    clientId = account.derivedClientId(),
                    username = account.username,
                    password = account.password,
                    onMessage = ::onDownlink,
                    onDisconnect = { reason -> disconnected.complete(reason) },
                )
                client = mqtt
                val rc = try {
                    mqtt.connect()
                } catch (e: Exception) {
                    _link.value = LinkState.Offline("连接失败: ${e.message}")
                    mqtt.disconnect()
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(RECONNECT_MAX_MS)
                    continue
                }
                if (rc != 0) {
                    _link.value = LinkState.Offline(brokerRejectText(rc))
                    mqtt.disconnect()
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(RECONNECT_MAX_MS)
                    continue
                }

                val topics = downlinkTopics(account.uid, account.deviceId)
                val subCodes = mqtt.subscribe(topics)
                settings.log("mqtt: 订阅 ${topics.size} 个主题 sub=${if (subCodes.isEmpty()) "none" else subCodes.joinToString(",")}")

                _link.value = LinkState.Online(host, 0)
                backoff = RECONNECT_MIN_MS
                if (_vin.value.length >= 17) queryStatus()

                // 阻塞等断线；断开后清状态、退避重连（重连前会重读凭据）。
                val reason = disconnected.await()
                mqtt.disconnect()
                client = null
                _link.value = LinkState.Offline("连接断开（$reason），重连中")
                _reconnects.value += 1
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(RECONNECT_MAX_MS)
            }
        }
    }

    private fun downlinkTopics(accountUid: Int, deviceId: String): List<String> = buildList {
        add("Xmart/Msg/User/$accountUid")
        add("Xmart/Msg/User/$accountUid/#")
        if (deviceId.isNotEmpty()) add("Xp/Msg/Push/$deviceId")
    }

    /** CONNACK 返回码 → 可读原因（MQTT 3.1.1 标准码；5=未授权 = 凭据失效/被轮换）。 */
    private fun brokerRejectText(rc: Int): String = when (rc) {
        1 -> "broker 拒绝连接（协议版本不符）"
        2 -> "broker 拒绝连接（clientId 被拒）"
        3 -> "broker 暂不可用，稍后自动重试"
        4 -> "broker 拒绝连接（用户名或密码错误）"
        5 -> "凭据未被授权（可能已被官方 App 轮换）——打开官方 App 刷新一次车况即可自动恢复"
        else -> "broker 拒绝连接（返回码 $rc）"
    }

    /** 主动查询全车状态（只读通道 service_type:19 / cmd_type:2，与小鹏友 readStatus 相同）。 */
    fun queryStatus() {
        val mqtt = client ?: return
        val v = _vin.value
        if (v.length < 17) return
        val uidStr = _uid.value.toString()
        val msgId = "10$uidStr${System.currentTimeMillis()}${(10..99).random()}"
        val payload = JSONObject().apply {
            put("protocol_ver", "2.0")
            put("msg_id", msgId)
            put("target_id", v)
            put("service_type", 19)
            put("msg_type", 2)
            put("msg_content", JSONObject().put("cmd_type", 2))
        }.toString()
        statusQueryAt = System.currentTimeMillis()
        try {
            mqtt.publish(uplinkTopic, payload)
            settings.log("mqtt: → st=19 状态查询")
        } catch (e: Exception) {
            statusQueryAt = 0
            settings.log("mqtt: 查询发布失败 ${e.message}")
        }
    }

    /** 下行处理：vin 判定 → 增量合并 → 界面派发 → 充电历史落盘。 */
    private fun onDownlink(topic: String, payload: String) {
        if (topic.startsWith("Mona/")) return // MONA 通道只读诊断，旁听应用直接忽略
        val msg = try {
            JSONObject(payload)
        } catch (_: Exception) {
            return
        }
        val msgVin = msg.optString("vin", "").trim()

        // 旁听自举：桥未带 VIN 时，用第一条下行的 vin 建车
        if (_vin.value.isEmpty() && msgVin.length >= 17) {
            _vin.value = msgVin
            settings.log("mqtt: VIN 自举 ${msgVin.take(6)}…")
            queryStatus()
        }

        // 多车串车第一道闸门：带 vin 且不等于当前 vin 的报文一律丢弃
        if (msgVin.length >= 17 && _vin.value.isNotEmpty() && msgVin != _vin.value) {
            settings.log("mqtt: 异车报文丢弃 vin=${msgVin.take(6)}…")
            return
        }

        val content = msg.optJSONObject("msg_content") ?: return
        val hasInstant = content.has("instant")

        // 查询在途：首条带 instant 的帧即回执，量 RTT
        if (hasInstant && statusQueryAt > 0) {
            val rtt = System.currentTimeMillis() - statusQueryAt
            statusQueryAt = 0
            val cur = _link.value
            if (cur is LinkState.Online) _link.value = cur.copy(rttMs = rtt)
        }

        if (hasInstant) {
            val merged = mergeDeep(_status.value ?: JSONObject(), content)
            _status.value = merged
            _statusAt.value = System.currentTimeMillis()
            observeChargeStatistics(merged)
        }
    }

    /** 深合并：只带变化子域的增量帧并入上一份完整状态（替换会清空未推送的域）。 */
    private fun mergeDeep(base: JSONObject, patch: JSONObject): JSONObject {
        val out = JSONObject(base.toString())
        val keys = patch.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val pv = patch.opt(k)
            val bv = out.opt(k)
            if (pv is JSONObject && bv is JSONObject) {
                out.put(k, mergeDeep(bv, pv))
            } else {
                out.put(k, pv)
            }
        }
        return out
    }

    private fun observeChargeStatistics(status: JSONObject) {
        val stats = status.optJSONObject("instant")?.optJSONObject("chargeStatistics") ?: return
        val completeTime = stats.optLong("completeTime", 0L)
        val usage = stats.optDouble("usageElectricity", 0.0)
        val chargeMs = stats.optLong("chargeTime", 0L)
        val added = stats.optDouble("addedRange", 0.0)
        if (chargeHistory.observe(completeTime, usage, chargeMs / 60_000, added)) {
            settings.log("charge: 落盘一条充电记录 t=$completeTime kwh=$usage")
            _chargeHistory.value = chargeHistory.all()
        }
    }
}

/** 设置页展示用的链路状态文案。 */
fun linkStateText(state: LinkState): String = when (state) {
    is LinkState.Online -> "已连接"
    is LinkState.Connecting -> "连接中"
    is LinkState.Offline -> "未连接"
}

fun linkStateExtra(state: LinkState): String = when (state) {
    is LinkState.Online -> if (state.rttMs > 0) "${state.rttMs}ms" else "—"
    is LinkState.Connecting -> "…"
    is LinkState.Offline -> state.reason
}
