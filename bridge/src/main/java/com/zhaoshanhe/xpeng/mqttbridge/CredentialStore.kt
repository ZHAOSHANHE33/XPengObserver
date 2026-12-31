package com.zhaoshanhe.xpeng.mqttbridge

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import de.robv.android.xposed.XposedBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * 凭据归集与去重发布。两条互补来源：
 *  1. OkHttp 响应体里的 `createMqttAccount/app` JSON（字段最全，含 expireTime / serverSsl）；
 *  2. Paho `MqttConnectOptions.setUserName/setPassword`（HTTP 栈被加固混淆时的兜底）。
 *
 * 纯旁路观察：绝不修改官方 App 的返回值、参数或调用顺序。
 *
 * 发布通道（按可靠度排序，全部尽力而为）：
 *  1. 模块 ContentProvider：模块进程存活时写入其私有目录，小鹏友可直接 `call` 读取；
 *  2. 显式广播给小鹏友：小鹏友进程存活时立即缓存到自己的 SharedPreferences；
 *  3. 公共 Download 文件 `xpeng-mqtt-owner.json`：备查，且在授予所有文件访问权限时可直读。
 */
object CredentialStore {

    private const val TAG = "XPengMqttBridge"
    private const val BROKER = "iot-app.xiaopeng.com:8883"
    private const val PROVIDER_URI = "content://com.zhaoshanhe.xpeng.mqttbridge.provider"
    private const val COMPANION_PKG = "com.logiconsole.xpcarinfo"
    private const val OBSERVER_PKG = "com.zhaoshanhe.xpengobserver"
    private const val ACTION_CREDENTIAL = "com.logiconsole.xpcarinfo.action.MQTT_CREDENTIAL"
    private const val MODULE_VERSION = "1.0.8"
    private val VIN_CHARS = Regex("^[A-HJ-NPR-Z0-9]{17}$")
    private val VIN_JSON = Regex("\"vin\"\\s*:\\s*\"([A-Za-z0-9]{17})[A-Za-z0-9]{0,7}\"")
    private val VIN_ESCAPED = Regex("\\\\\"vin\\\\\"\\s*:\\s*\\\\\"([A-Za-z0-9]{17})[A-Za-z0-9]{0,7}\\\\\"")
    private val VIN_XML = Regex("(?i)name=\"[^\"]{0,48}vin[^\"]{0,48}\"[^>]*>([A-Za-z0-9]{17})<")
    private val VIN_PLAIN = Regex("(?i)\\bvin\\b[^A-Za-z0-9]{1,8}([A-Za-z0-9]{17})")
    private val VIN_GENERIC = Regex("\\b(L[A-HJ-NPR-Z0-9]{16})\\b")

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var hostClassLoader: ClassLoader? = null

    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "xpeng-bridge").apply { isDaemon = true }
    }

    private var lastPublished: String = ""
    private var lastBodyKey: Int = 0
    private var lastVin: String = ""
    private var userName: String = ""
    private var password: String = ""
    private var lastClientId: String = ""
    private var lastUser: String = ""
    private var lastPass: String = ""
    private var lastServer: String = BROKER
    private var lastExpire: Long = 0L
    private var vinSource: String = ""

    @Volatile
    private var runtimeDebug: Boolean = false
    private var vinScanStarted: Boolean = false

    // —— 诊断状态（写进 Download/xpeng-bridge-status-<proc>.json，模块界面可读）——
    private var okhttpState: String = "pending"
    private var pahoState: String = "pending"
    private var lastEvent: String = "attached"
    private var httpMatched: Int = 0
    private var lastHttpAt: Long = 0L
    private var lastMatch: String = ""
    private var publishedAt: Long = 0L
    private var publishedUid: String = ""
    private var lastError: String = ""
    private var lastProc: String = "main"

    /** 仅当模块界面打开调试日志开关时才写详细日志；默认只写 hook 状态变化。 */
    fun debugEnabled(): Boolean {
        if (runtimeDebug) return true
        return appContext?.let { runCatching { BridgePrefs.isDebugLog(it) }.getOrDefault(false) } ?: false
    }

    /** 模块界面通过显式广播实时下发的调试开关（ColorOS 下 MediaStore 跨包查询不可靠）。 */
    fun setRuntimeDebug(enabled: Boolean) {
        runtimeDebug = enabled
        XposedBridge.log("$TAG debug log ${if (enabled) "enabled" else "disabled"}")
        writeStatus()
    }

    private fun dbg(msg: String) {
        if (debugEnabled()) XposedBridge.log("$TAG $msg")
    }

    fun bindHostClassLoader(cl: ClassLoader) {
        hostClassLoader = cl
    }

    fun bindContext(context: Context, cl: ClassLoader? = null) {
        appContext = context.applicationContext
        if (cl != null) hostClassLoader = cl
    }

    /** handleLoadPackage 时 Application 尚未创建，第一次需要时再补一次绑定。 */
    private fun ensureContext(): Context? {
        appContext?.let { return it }
        return runCatching {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getDeclaredMethod("currentApplication").invoke(null) as? Context
            if (app != null) bindContext(app, app.classLoader)
            app
        }.getOrNull()
    }

    fun recordHook(name: String, ok: Boolean, msg: String) {
        val changed: Boolean
        synchronized(lock) {
            val old = if (name == "okhttp") okhttpState else pahoState
            val next = if (ok) "ok" else msg
            changed = old != next
            if (name == "okhttp") okhttpState = next else pahoState = next
            lastEvent = msg
        }
        // hook 安装结果每个进程只打一次 LSPosed 日志，便于一眼确认挂载时机。
        if (changed) XposedBridge.log("$TAG $msg")
        requestStatus()
    }

    fun recordError(msg: String) {
        val changed: Boolean
        synchronized(lock) {
            changed = lastError != msg
            lastError = msg
            lastEvent = msg
        }
        if (changed) XposedBridge.log("$TAG $msg")
        requestStatus()
    }

    private fun requestStatus() {
        runCatching { worker.execute { writeStatus() } }
    }

    /** 在 HTTP 响应里发现了疑似 MQTT 凭据或车辆列表；解析与发布放后台线程，不拖慢官方 App。 */
    fun onHttpBody(body: String) {
        if (body.length < 16 || body.length > 2_000_000) return
        val hasAccount = body.contains("xmart:app:") || (body.contains("clientId") && body.contains("password"))
        val hasVehicle = body.contains("\"vehicles\"") && body.contains("\"vin\"")
        if (!hasAccount && !hasVehicle) return
        val key = body.length * 31 + body.hashCode()
        synchronized(lock) {
            if (key == lastBodyKey) return
            lastBodyKey = key
        }
        runCatching { worker.execute { processBody(body) } }
    }

    private fun processBody(body: String) {
        synchronized(lock) {
            httpMatched += 1
            lastHttpAt = System.currentTimeMillis()
        }
        val expectAccount = body.contains("clientId") && body.contains("password")
        val expectVin = body.contains("\"vehicles\"") && body.contains("\"vin\"")
        val root = runCatching { JSONObject(body) }.getOrNull()
        if (root == null) {
            if (body.contains("xmart:app:")) dbg("http body with xmart:app is not plain JSON, len=${body.length}")
            writeStatus()
            return
        }
        if (expectVin) {
            val vin = runCatching { extractFirstVin(root) }.getOrNull().orEmpty()
            if (vin.isNotBlank() && vin != lastVin) {
                lastVin = vin
                // 之前只从 Paho 拿到过账号、还没带 vin：补发一次带 vin 的凭据，供小鹏友直接选车。
                if (lastClientId.isNotBlank() && lastPass.isNotBlank()) {
                    publish(lastClientId, lastUser, lastPass, lastServer, lastExpire)
                }
            }
        }
        if (!expectAccount) {
            writeStatus()
            return
        }
        val account = findMqttAccount(root)
        if (account == null) {
            synchronized(lock) { lastMatch = "json-no-account" }
            writeStatus()
            return
        }
        val clientId = account.optString("clientId")
        val user = account.optString("username").ifBlank { clientId }
        val pass = account.optString("password")
        if (!clientId.startsWith("xmart:app:") || pass.isBlank()) {
            synchronized(lock) { lastMatch = "json-rejected" }
            dbg("account json rejected: prefix=${clientId.startsWith("xmart:app:")} passLen=${pass.length}")
            writeStatus()
            return
        }
        synchronized(lock) {
            userName = user
            password = pass
            lastMatch = "http"
        }
        val server = account.optString("serverSsl").ifBlank { BROKER }
        val expire = account.optLong("expireTime", 0L)
        publish(clientId, user, pass, server, expire)
        writeStatus()
    }

    /** Paho 连接参数兜底：clientId 即 username，格式为 xmart:app:<uid>:<deviceId>。 */
    fun onPahoUser(user: String) {
        if (!user.startsWith("xmart:app:")) return
        runCatching {
            worker.execute {
                var pass = ""
                synchronized(lock) {
                    userName = user
                    lastMatch = "paho"
                    pass = password
                }
                if (pass.isNotBlank()) publish(user, user, pass, BROKER, 0L)
            }
        }
    }

    fun onPahoPassword(pass: String) {
        if (pass.isBlank()) return
        runCatching {
            worker.execute {
                var user = ""
                synchronized(lock) {
                    password = pass
                    lastMatch = "paho"
                    user = userName
                }
                if (user.startsWith("xmart:app:")) publish(user, user, pass, BROKER, 0L)
            }
        }
    }

    /** Paho 收到的下行报文：车端回执/推送里通常带 vin，用于补全凭据里的车辆信息。 */
    fun onMqttPayload(bytes: ByteArray) {
        if (bytes.size !in 16..1_500_000) return
        runCatching {
            worker.execute {
                val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return@execute
                if (!text.contains("vin", ignoreCase = true)) return@execute
                val vin = VIN_JSON.find(text)?.groupValues?.getOrNull(1)
                    ?: VIN_ESCAPED.find(text)?.groupValues?.getOrNull(1)
                    ?: return@execute
                noteVin(vin, "mqtt")
            }
        }
    }

    /** 记录 VIN；若凭据已经就绪则立即补发一份带 vin 的凭据给小鹏友。 */
    private fun noteVin(rawVin: String, source: String) {
        val vin = rawVin.trim().uppercase()
        if (vin.length != 17 || !VIN_CHARS.matches(vin)) return
        val needPublish: Boolean
        val cid: String
        val usr: String
        val pwd: String
        val srv: String
        val exp: Long
        synchronized(lock) {
            if (vin == lastVin) return
            lastVin = vin
            vinSource = source
            lastEvent = "vin captured via=$source"
            needPublish = lastClientId.isNotBlank() && lastPass.isNotBlank()
            cid = lastClientId
            usr = lastUser
            pwd = lastPass
            srv = lastServer
            exp = lastExpire
        }
        XposedBridge.log("$TAG vin captured via=$source")
        if (needPublish) publish(cid, usr, pwd, srv, exp)
        writeStatus()
    }

    /**
     * 官方 App 的 HTTP 响应若不是通过 `ResponseBody.string()/bytes()` 读取（例如
     * Retrofit + Gson 走 `charStream()`），VIN 只能从官方 App 自己的本地数据里找。
     * 桥运行在官方 App 进程内，可以直接读它的私有目录；后台线程限时限量扫描。
     */
    private fun maybeScanLocalVin(ctx: Context) {
        synchronized(lock) {
            if (vinScanStarted || lastVin.isNotBlank()) return
            vinScanStarted = true
        }
        runCatching { worker.execute { scanLocalVin(ctx) } }
    }

    private fun scanLocalVin(ctx: Context) {
        if (lastVin.isNotBlank()) return
        val roots = listOfNotNull(
            ctx.dataDir,
            ctx.filesDir,
            runCatching { ctx.getExternalFilesDir(null) }.getOrNull(),
        ).distinct()
        var files = 0
        var totalBytes = 0L
        val maxFiles = 350
        val maxFileSize = 8L * 1024 * 1024
        val maxTotal = 40L * 1024 * 1024
        val skipDirs = setOf("cache", "code_cache", "lib", "oat", "app_webview", "no_backup")
        val skipExt = setOf("so", "apk", "dex", "png", "jpg", "jpeg", "webp", "mp4", "ttf", "otf", "zip")
        val stack = ArrayDeque<File>()
        roots.forEach { stack.add(it) }
        while (stack.isNotEmpty() && files < maxFiles && totalBytes < maxTotal) {
            val dir = stack.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (f in children) {
                if (lastVin.isNotBlank()) return
                if (f.isDirectory) {
                    if (f.name !in skipDirs) stack.add(f)
                    continue
                }
                if (!f.isFile || !f.canRead()) continue
                val len = f.length()
                if (len !in 16..maxFileSize) continue
                if (f.extension.lowercase() in skipExt) continue
                files += 1
                totalBytes += len
                val text = runCatching { String(f.readBytes(), Charsets.ISO_8859_1) }.getOrNull() ?: continue
                val vin = findVinInText(text)
                if (vin != null) {
                    XposedBridge.log("$TAG vin found in local app data")
                    noteVin(vin, "local")
                    return
                }
            }
        }
    }

    private fun findVinInText(text: String): String? {
        if (!text.contains("vin", ignoreCase = true)) return null
        for (re in arrayOf(VIN_JSON, VIN_XML, VIN_PLAIN, VIN_ESCAPED)) {
            val m = re.find(text) ?: continue
            val v = m.groupValues.getOrNull(1)?.uppercase() ?: continue
            if (v.length == 17 && VIN_CHARS.matches(v)) return v
        }
        // 兜底：中国 VIN 以 L 开头且带校验位，可过滤掉大多数随机串。
        return VIN_GENERIC.findAll(text)
            .take(50)
            .map { it.groupValues[1] }
            .firstOrNull { isValidVinChecksum(it) }
    }

    private fun isValidVinChecksum(vin: String): Boolean {
        if (vin.length != 17) return false
        val weights = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)
        val trans = mapOf(
            '0' to 0, '1' to 1, '2' to 2, '3' to 3, '4' to 4, '5' to 5, '6' to 6, '7' to 7,
            '8' to 8, '9' to 9, 'A' to 1, 'B' to 2, 'C' to 3, 'D' to 4, 'E' to 5, 'F' to 6,
            'G' to 7, 'H' to 8, 'J' to 1, 'K' to 2, 'L' to 3, 'M' to 4, 'N' to 5, 'P' to 7,
            'R' to 9, 'S' to 2, 'T' to 3, 'U' to 4, 'V' to 5, 'W' to 6, 'X' to 7, 'Y' to 8,
            'Z' to 9,
        )
        var sum = 0
        for (i in 0 until 17) {
            if (i == 8) continue
            val v = trans[vin[i]] ?: return false
            sum += v * weights[i]
        }
        val rem = sum % 11
        val expected = if (rem == 10) 'X' else ('0' + rem)
        return vin[8] == expected
    }

    private fun publish(
        clientId: String,
        user: String,
        pass: String,
        server: String,
        expire: Long,
    ) {
        val json = JSONObject().apply {
            put("clientId", clientId)
            put("username", user)
            put("password", pass)
            put("serverSsl", server)
            if (expire > 0) put("expireTime", expire)
            if (lastVin.isNotBlank()) put("vin", lastVin)
        }.toString()
        if (json == lastPublished) return
        lastPublished = json
        lastClientId = clientId
        lastUser = user
        lastPass = pass
        lastServer = server
        lastExpire = expire
        val ctx = ensureContext()
        if (ctx == null) {
            synchronized(lock) {
                lastError = "publish skipped: no host context"
                lastEvent = lastError
            }
            writeStatus()
            return
        }
        val uid = clientId.split(":").getOrElse(2) { "" }
        synchronized(lock) {
            publishedAt = System.currentTimeMillis()
            publishedUid = uid
            lastEvent = "credential published uid=$uid via=${lastMatch.ifBlank { "?" }}"
        }
        // 1) 显式广播给小鹏友与我的小鹏：运行中的消费端立即缓存，绕开 ColorOS 关联启动拦截。
        // 注意：不能从官方 App 进程调本模块 ContentProvider——Android 11+ 包可见性下
        // 官方 App 解析不到本模块 authority（会报 Unknown authority），广播不依赖它。
        for (pkg in listOf(COMPANION_PKG, OBSERVER_PKG)) {
            runCatching {
                val intent = Intent(ACTION_CREDENTIAL).setPackage(pkg).putExtra("json", json)
                ctx.sendBroadcast(intent)
            }.onFailure {
                synchronized(lock) { lastError = "broadcast: ${it.javaClass.simpleName}: ${it.message}" }
            }
        }
        // 2) 公共 Download：备查；有所有文件访问权限时可直读兜底
        runCatching { writeDownload(ctx, "xpeng-mqtt-owner.json", json) }
            .onFailure {
                synchronized(lock) { lastError = "download write: ${it.javaClass.simpleName}: ${it.message}" }
            }
        // 仍未拿到 VIN 时，尝试从官方 App 自己的本地数据里找一次（后台线程，单次）。
        if (lastVin.isBlank()) maybeScanLocalVin(ctx)
        dbg("credential published uid=$uid len=${json.length}")
        writeStatus()
    }

    private fun findMqttAccount(obj: JSONObject): JSONObject? {
        if (obj.has("clientId") && obj.has("password")) return obj
        val keys = obj.keys()
        while (keys.hasNext()) {
            when (val child = obj.opt(keys.next())) {
                is JSONObject -> findMqttAccount(child)?.let { return it }
                is JSONArray -> {
                    for (i in 0 until child.length()) {
                        val item = child.optJSONObject(i) ?: continue
                        findMqttAccount(item)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun extractFirstVin(root: JSONObject): String {
        val vehicles = root.optJSONArray("vehicles")
            ?: root.optJSONObject("data")?.optJSONArray("vehicles")
        if (vehicles != null) {
            for (i in 0 until vehicles.length()) {
                val vin = vehicles.optJSONObject(i)?.optString("vin") ?: continue
                if (vin.length >= 17) return vin
            }
        }
        // 不同版本接口层级可能不同：递归兜底找任意 vin 字段（限深度与数组长度，避免大响应耗时）。
        return findVinDeep(root, 0).orEmpty()
    }

    private fun findVinDeep(value: Any?, depth: Int): String? {
        if (depth > 6) return null
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k.equals("vin", ignoreCase = true)) {
                        val v = value.optString(k)
                        if (v.length in 17..24) return v
                    }
                }
                val walk = value.keys()
                while (walk.hasNext()) {
                    findVinDeep(value.opt(walk.next()), depth + 1)?.let { return it }
                }
            }
            is JSONArray -> {
                val limit = minOf(value.length(), 20)
                for (i in 0 until limit) {
                    findVinDeep(value.opt(i), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun currentProcessSuffix(): String = runCatching {
        val name = Application.getProcessName()
        val pkg = appContext?.packageName ?: "com.xiaopeng.mycarinfo"
        if (name.isNullOrBlank() || name == pkg) "main" else name.substringAfterLast(':')
    }.getOrDefault("main")

    private fun writeStatus() {
        val ctx = appContext ?: return
        val proc = currentProcessSuffix()
        lastProc = proc
        val payload = synchronized(lock) {
            JSONObject().apply {
                put("module", MODULE_VERSION)
                put("proc", proc)
                put("updatedAt", System.currentTimeMillis())
                put("okhttp", okhttpState)
                put("paho", pahoState)
                put("lastEvent", lastEvent)
                put("httpMatched", httpMatched)
                put("lastHttpAt", lastHttpAt)
                put("lastMatch", lastMatch)
                put("vin", lastVin)
                put("vinSource", vinSource)
                put("publishedAt", publishedAt)
                put("publishedUid", publishedUid)
                put("lastError", lastError)
            }
        }.toString()
        val safeProc = proc.lowercase().replace(Regex("[^a-z0-9_]"), "_").ifBlank { "main" }
        runCatching { writeDownload(ctx, "xpeng-bridge-status-$safeProc.json", payload) }
    }

    private fun writeDownload(ctx: Context, name: String, content: String) {
        val resolver = ctx.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        // 先查同名条目复用，避免每次刷新在 Download 里堆积一堆 (1)(2)(3)。
        val existing = runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.DISPLAY_NAME}=?",
                arrayOf(name),
                null,
            )?.use { c ->
                if (c.moveToFirst()) Uri.withAppendedPath(collection, c.getLong(0).toString()) else null
            }
        }.getOrNull()
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = existing ?: resolver.insert(collection, values) ?: return
        val out = resolver.openOutputStream(uri) ?: return
        out.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
    }
}
