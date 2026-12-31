package com.zhaoshanhe.xpeng.mqttbridge

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore

/**
 * 调试日志开关：以公共 Download 下是否存在 `xpeng-bridge-debug` 文件为准。
 * Hook 运行在官方 App 进程，无法读本模块私有 SharedPreferences，
 * 因此用 MediaStore 作为跨进程共享开关（无需任何存储权限）。
 */
object BridgePrefs {
    private const val FLAG_NAME = "xpeng-bridge-debug"

    fun isDebugLog(context: Context): Boolean = runCatching {
        val cursor = context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME}=?",
            arrayOf(FLAG_NAME),
            null,
        )
        cursor?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    fun setDebugLog(context: Context, enabled: Boolean): Boolean {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val existing = resolver.query(
            collection, arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME}=?", arrayOf(FLAG_NAME), null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        if (!enabled) {
            if (existing != null) {
                resolver.delete(
                    android.net.Uri.withAppendedPath(collection, existing.toString()),
                    null, null,
                )
            }
            return false
        }
        if (existing != null) return true
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, FLAG_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(collection, values) ?: return false
        resolver.openOutputStream(uri)?.use { it.write("debug=1\n".toByteArray()) }
        return true
    }
}
