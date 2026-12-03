package com.yourtime.app

import android.app.Application
import com.yourtime.app.data.Repo
import com.yourtime.app.service.ComponentGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class YourTimeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        // Self-check at every process start (app start, boot, update): component state, left-over pause, switcher,
        // and a clear card / notification for anything missing.
        com.yourtime.app.service.SelfCheck.run(this, "process start")
        // Protection off -> the accessibility service is hidden from Android's installed list; on -> shown again.
        // Runs at every process start (app start, boot, update) and whenever the master switch changes.
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            Repo.data.map { it.settings.master }.distinctUntilChanged().collect { ComponentGuard.sync(this@YourTimeApp) }
        }
    }
}
