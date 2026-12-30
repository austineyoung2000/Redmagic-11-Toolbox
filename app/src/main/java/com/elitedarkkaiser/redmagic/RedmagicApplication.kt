package com.elitedarkkaiser.redmagic

import android.app.Application

class RedmagicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        RomSettingsLauncherIntegration.initialize(this)
        if (DeviceCompatibility.isSupportedDevice()) RootShell.initialize(this)
    }
}
