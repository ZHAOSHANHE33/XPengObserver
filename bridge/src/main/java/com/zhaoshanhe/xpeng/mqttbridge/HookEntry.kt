package com.zhaoshanhe.xpeng.mqttbridge

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * LSPosed 入口：只挂小鹏官方 App，纯旁路观察，不改动任何返回值。
 *
 * 官方 App 经过加固（壳 dex 在启动后动态解密/加载真实 dex），`handleLoadPackage`
 * 时拿到的 classLoader 看不到 OkHttp / Paho 类，必须等 Application 真正创建后
 * 用 `Application.classLoader` 再挂一次，并在 Activity.onResume 时兜底重试。
 *
 * Hook 点一：OkHttp `ResponseBody.string()` / `bytes()`
 *   覆盖 `createMqttAccount/app` 响应，拿到 clientId / username / password /
 *   serverSsl / expireTime，以及车辆列表响应里的 vin。
 *
 * Hook 点二：Eclipse Paho `MqttConnectOptions.setUserName / setPassword`
 *   官方 App 的 HTTP 栈被加固混淆时，仍能从 MQTT 连接参数兜底拿到用户名密码。
 */
class HookEntry : IXposedHookLoadPackage {

    companion object {
        private const val TARGET = "com.xiaopeng.mycarinfo"

        @Volatile
        private var okhttpHooked = false

        @Volatile
        private var pahoHooked = false

        @Volatile
        private var lifecycleHooked = false

        @Volatile
        private var debugReceiverRegistered = false

        private const val ACTION_DEBUG_LOG = "com.zhaoshanhe.xpeng.mqttbridge.action.DEBUG_LOG"
    }

    /**
     * 监听模块界面发来的调试日志开关广播。官方 App 进程与模块的私有 SharedPreferences
     * 不互通，且 ColorOS 下 MediaStore 查询是跨包隔离的，所以开关只能用显式广播
     * 实时送达运行中的官方 App 进程。
     */
    private fun registerDebugReceiver(app: Application) {
        if (debugReceiverRegistered) return
        synchronized(this) {
            if (debugReceiverRegistered) return
            debugReceiverRegistered = true
        }
        runCatching {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action != ACTION_DEBUG_LOG) return
                    CredentialStore.setRuntimeDebug(intent.getBooleanExtra("enabled", false))
                }
            }
            val filter = IntentFilter(ACTION_DEBUG_LOG)
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET) return
        val cl = lpparam.classLoader
        runCatching { CredentialStore.bindHostClassLoader(cl) }
        runCatching { installLifecycleHooks(cl) }
            .onFailure { CredentialStore.recordError("installLifecycle failed: ${it.javaClass.simpleName}: ${it.message}") }
        // 未加固环境 / 壳尚未替换 classLoader 时，这里就能挂上
        installOnLoader(cl, "loadPackage")
    }

    /**
     * 在系统生命周期节点重新尝试挂载 Hook。
     *
     * 加固壳会在 `attachBaseContext` 中把真实 dex 注入 classLoader，`handleLoadPackage`
     * 执行得太早。`Instrumentation.callApplicationOnCreate` 的 after 阶段 Application
     * 已创建，`app.classLoader` 才是能看到业务类的加载器。`Activity.onResume` 再兜底一次。
     */
    private fun installLifecycleHooks(cl: ClassLoader) {
        synchronized(this) {
            if (lifecycleHooked) return
            lifecycleHooked = true
        }
        // 系统类走 bootstrap/system classLoader，避免被加固壳的 classLoader 干扰。
        val sys = ClassLoader.getSystemClassLoader()
        val instr = XposedHelpers.findClassIfExists("android.app.Instrumentation", sys)
        if (instr != null) {
            XposedHelpers.findAndHookMethod(
                instr,
                "callApplicationOnCreate",
                Application::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val app = param.args.getOrNull(0) as? Application ?: return
                        CredentialStore.bindContext(app, app.classLoader)
                        registerDebugReceiver(app)
                        installOnLoader(app.classLoader, "application")
                    }
                },
            )
        }
        val activity = XposedHelpers.findClassIfExists("android.app.Activity", sys)
        if (activity != null) {
            XposedHelpers.findAndHookMethod(
                activity,
                "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        val app = act.application
                        if (app != null) {
                            CredentialStore.bindContext(app, app.classLoader ?: act.classLoader)
                            registerDebugReceiver(app)
                        }
                        installOnLoader(app?.classLoader ?: act.classLoader, "activity")
                    }
                },
            )
        }
    }

    @Synchronized
    private fun installOnLoader(cl: ClassLoader, source: String) {
        if (okhttpHooked && pahoHooked) return
        if (!okhttpHooked) {
            runCatching { hookOkHttp(cl) }
                .onSuccess { installed ->
                    if (installed) {
                        okhttpHooked = true
                        CredentialStore.recordHook("okhttp", true, "okhttp3.ResponseBody hooked via $source")
                    } else {
                        CredentialStore.recordHook("okhttp", false, "okhttp3.ResponseBody not visible via $source")
                    }
                }
                .onFailure {
                    CredentialStore.recordHook(
                        "okhttp",
                        false,
                        "hookOkHttp failed via $source: ${it.javaClass.simpleName}: ${it.message}",
                    )
                }
        }
        if (!pahoHooked) {
            runCatching { hookPaho(cl) }
                .onSuccess { installed ->
                    if (installed) {
                        pahoHooked = true
                        CredentialStore.recordHook("paho", true, "Paho MqttConnectOptions hooked via $source")
                    } else {
                        CredentialStore.recordHook("paho", false, "Paho MqttConnectOptions not visible via $source")
                    }
                }
                .onFailure {
                    CredentialStore.recordHook(
                        "paho",
                        false,
                        "hookPaho failed via $source: ${it.javaClass.simpleName}: ${it.message}",
                    )
                }
        }
    }

    private fun hookOkHttp(cl: ClassLoader): Boolean {
        val body = XposedHelpers.findClassIfExists("okhttp3.ResponseBody", cl)
            ?: runCatching { Class.forName("okhttp3.ResponseBody", false, cl) }.getOrNull()
            ?: return false
        XposedHelpers.findAndHookMethod(
            body,
            "string",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val text = param.result as? String ?: return
                    runCatching { CredentialStore.onHttpBody(text) }
                }
            },
        )
        // 业务层也可能直接拿 bytes()（例如自带解密拦截器），一并观察；失败不影响 string。
        runCatching {
            XposedHelpers.findAndHookMethod(
                body,
                "bytes",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val bytes = param.result as? ByteArray ?: return
                        if (bytes.size in 16..2_000_000) {
                            runCatching { CredentialStore.onHttpBody(String(bytes, Charsets.UTF_8)) }
                        }
                    }
                },
            )
        }
        return true
    }

    private fun hookPaho(cl: ClassLoader): Boolean {
        val opts = XposedHelpers.findClassIfExists(
            "org.eclipse.paho.client.mqttv3.MqttConnectOptions",
            cl,
        ) ?: runCatching {
            Class.forName("org.eclipse.paho.client.mqttv3.MqttConnectOptions", false, cl)
        }.getOrNull() ?: return false
        XposedHelpers.findAndHookMethod(
            opts,
            "setUserName",
            String::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    (param.args.getOrNull(0) as? String)?.let {
                        runCatching { CredentialStore.onPahoUser(it) }
                    }
                }
            },
        )
        XposedHelpers.findAndHookMethod(
            opts,
            "setPassword",
            CharArray::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    (param.args.getOrNull(0) as? CharArray)?.concatToString()?.let {
                        runCatching { CredentialStore.onPahoPassword(it) }
                    }
                }
            },
        )
        // 观察 Paho 收到的下行报文：官方 App 刷新车况时车端回执/推送里带 vin；
        // 官方 App 的 HTTP 栈若不用 ResponseBody.string()/bytes()（例如 Retrofit + Gson
        // 走 charStream），这是拿到 VIN 最可靠的来源。纯旁路复制字节数组，不改报文。
        hookMqttMessage(cl)
        return true
    }

    private fun hookMqttMessage(cl: ClassLoader) {
        runCatching {
            val msgCls = XposedHelpers.findClassIfExists(
                "org.eclipse.paho.client.mqttv3.MqttMessage",
                cl,
            ) ?: runCatching {
                Class.forName("org.eclipse.paho.client.mqttv3.MqttMessage", false, cl)
            }.getOrNull() ?: return
            val feed = { obj: Any? ->
                val payload = runCatching {
                    XposedHelpers.callMethod(obj, "getPayload") as? ByteArray
                }.getOrNull()
                if (payload != null && payload.size in 16..1_500_000) {
                    runCatching { CredentialStore.onMqttPayload(payload) }
                }
            }
            XposedBridge.hookAllConstructors(msgCls, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    feed(param.thisObject)
                }
            })
            runCatching {
                XposedHelpers.findAndHookMethod(
                    msgCls,
                    "setPayload",
                    ByteArray::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            feed(param.thisObject)
                        }
                    },
                )
            }
        }.onFailure {
            CredentialStore.recordError("hookMqttMessage failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }
}
