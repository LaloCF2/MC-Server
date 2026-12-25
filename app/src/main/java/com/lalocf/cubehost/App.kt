package com.lalocf.cubehost

import android.app.Application
import android.content.Context
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Notifications
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.updates.InstalledState
import com.lalocf.cubehost.updates.UpdateWorker

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        AppPaths.init(this)
        com.lalocf.cubehost.core.Device.init(this)
        Settings.init(this)
        Notifications.createChannels(this)
        InstalledState.load()
        JavaRuntime.load()
        com.lalocf.cubehost.runtime.WebRtcNatives.load()
        com.lalocf.cubehost.tools.OnlineAddress.load()
        com.lalocf.cubehost.tools.Texts.load()
        UpdateWorker.schedule(this)
        com.lalocf.cubehost.remote.RemoteStore.load()
        com.lalocf.cubehost.server.Planner.start()
        if (com.lalocf.cubehost.remote.RemoteClient.on) com.lalocf.cubehost.remote.RemoteClient.start() else com.lalocf.cubehost.remote.RemoteHost.sync(this)
    }

    companion object {
        lateinit var instance: App
            private set
        val ctx: Context get() = instance
    }
}
