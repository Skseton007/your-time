package com.yourtime.app.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.yourtime.app.data.Repo

/**
 * Layer 1: while protection (the master switch) is OFF, the accessibility service component is disabled, so Android
 * does not even list Your Time as an installed accessibility service (apps that scan the installed list find nothing).
 *
 * The manifest keeps the component ENABLED by default on purpose: a fresh install can be switched on in Settings, and
 * an update can never leave a service the user turned on unavailable. Android keeps an explicit "disabled" across
 * updates, so a hidden service stays hidden. If the saved data could not be read, the component is left as it is.
 */
object ComponentGuard {
    fun sync(c: Context) {
        if (!Repo.loadedOk) return
        val want = Repo.data.value.settings.master
        runCatching {
            val pm = c.packageManager
            val cn = ComponentName(c, GuardService::class.java)
            val shown = pm.getComponentEnabledSetting(cn) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (want == shown) return
            if (!want) PaymentGuard.turnOff(c, "protection off")     // leave Android's list first (switcher mode)
            pm.setComponentEnabledSetting(cn,
                if (want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
            SwitchLog.add(c, want, if (want) "service shown again (protection on)" else "service hidden (protection off)")
        }
    }
}
