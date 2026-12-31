package com.zhaoshanhe.xpeng.mqttbridge

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import java.io.File

/**
 * 凭据中转 ContentProvider。
 *
 * LSPosed hook 运行在官方 App 进程里，不能直接写本模块私有目录；统一通过本 Provider
 * 做一次 IPC 落到 `filesDir/mqtt-owner.json`。小鹏友只读查询同一个 Provider，
 * 全程不需要存储权限，也不依赖公共 Download 目录的 SELinux / Scoped Storage 限制。
 *
 * 调用方白名单：官方 App、小鹏友、本模块自身。
 */
class MqttBridgeProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.zhaoshanhe.xpeng.mqttbridge.provider"
        const val METHOD_PUBLISH = "publish"
        const val METHOD_GET = "get"
        const val EXTRA_JSON = "json"
        const val EXTRA_OK = "ok"
        private const val FILE_NAME = "mqtt-owner.json"
        private val ALLOWED = setOf(
            "com.xiaopeng.mycarinfo",
            "com.logiconsole.xpcarinfo",
            "com.zhaoshanhe.xpengobserver",
            "com.zhaoshanhe.xpeng.mqttbridge",
        )
    }

    private fun storeFile(): File? = context?.filesDir?.let { File(it, FILE_NAME) }

    @Volatile
    private var cachedJson: String? = null

    private fun allowedCaller(): Boolean {
        val ctx = context ?: return false
        val uid = Binder.getCallingUid()
        val pkgs = ctx.packageManager.getPackagesForUid(uid) ?: return false
        return pkgs.any { it in ALLOWED }
    }

    override fun onCreate(): Boolean {
        cachedJson = storeFile()?.takeIf { it.exists() }?.readText()
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!allowedCaller()) return null
        val out = Bundle()
        when (method) {
            METHOD_PUBLISH -> {
                val json = extras?.getString(EXTRA_JSON) ?: return null
                // 只接受看起来像 MQTT 凭据的 JSON，防止垃圾写入。
                if (!json.contains("xmart:app:") || !json.contains("\"password\"")) return null
                storeFile()?.writeText(json)
                cachedJson = json
                out.putBoolean(EXTRA_OK, true)
            }
            METHOD_GET -> {
                val json = cachedJson ?: storeFile()?.takeIf { it.exists() }?.readText()
                cachedJson = json
                out.putString(EXTRA_JSON, json)
            }
        }
        return out
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Int = 0
}
