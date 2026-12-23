package com.yourtime.app.service

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import java.lang.reflect.Proxy

/**
 * Android itself tells us when an app comes to the front or leaves it (0.7.0), so nobody has to keep looking.
 *
 * Uses ActivityManager.addOnUidImportanceListener: a system API, reached by reflection, that only needs the Usage access
 * the switcher already has. If a phone does not offer it, [start] returns false and KeeperService polls as before.
 * Do NOT use the overload with a uid list: on the vivo (Android 16) it registers without an error but calls get lost.
 * The callback only says "this app's process is (not) on top"; KeeperService confirms with the usage events.
 */
class FrontWatch(private val ctx: Context, private val onChange: (uid: Int, front: Boolean) -> Unit) {
    private var listener: Any? = null
    val active get() = listener != null

    fun start(): Boolean {
        if (active) return true
        return runCatching {
            val type = Class.forName("android.app.ActivityManager\$OnUidImportanceListener")
            val l = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, m, args ->
                when (m.name) {
                    "onUidImportance" -> { onChange(args[0] as Int, (args[1] as Int) <= FRONT); null }
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.get(0)
                    "toString" -> "FrontWatch"
                    else -> null
                }
            }
            ActivityManager::class.java.getMethod("addOnUidImportanceListener", type, Int::class.javaPrimitiveType)
                .invoke(ctx.getSystemService(ActivityManager::class.java), l, FRONT)
            listener = l
        }.onFailure { Log.w("YT-Switch", "front callback not available, polling instead: ${it.cause ?: it}") }.isSuccess
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        runCatching {
            val type = Class.forName("android.app.ActivityManager\$OnUidImportanceListener")
            ActivityManager::class.java.getMethod("removeOnUidImportanceListener", type)
                .invoke(ctx.getSystemService(ActivityManager::class.java), l)
        }
    }

    private companion object { const val FRONT = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND }
}
