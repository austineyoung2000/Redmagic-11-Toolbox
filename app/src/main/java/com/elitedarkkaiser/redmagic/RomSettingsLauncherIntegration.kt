package com.elitedarkkaiser.redmagic

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.PatternMatcher
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Optional, versioned ROM Settings navigation contract. No root, hardware writes, ROM
 * fingerprint guessing, or modification of other packages. Only our own launcher alias
 * is changed; MainActivity, the ROM alias, tiles, services and widgets stay enabled.
 */
internal object RomSettingsLauncherIntegration {
    private const val TAG = "ToolboxRomEntry"
    private const val SETTINGS_PACKAGE = "com.android.settings"
    internal const val CONTRACT = "com.elitedarkkaiser.redmagic.ROM_SETTINGS_ENTRY_VERSION"
    private const val SUPPORTED_VERSION = 1
    private var receiverRegistered = false

    internal fun shouldHideLauncher(
        device: String?,
        systemSettings: Boolean,
        settingsEnabled: Boolean,
        contractVersion: Int,
        homeLaunchable: Boolean,
        toolboxEntryLaunchable: Boolean
    ): Boolean = device.equals("NX809J", ignoreCase = true) &&
        systemSettings && settingsEnabled && contractVersion == SUPPORTED_VERSION &&
        homeLaunchable && toolboxEntryLaunchable

    fun initialize(context: Context) {
        val app = context.applicationContext
        reconcile(app)
        // No polling. Recover a hidden launcher if Settings is replaced, disabled, or
        // removed while Toolbox is running. A fresh process/boot also reconciles.
        if (!receiverRegistered && Build.DEVICE.equals("NX809J", ignoreCase = true)) {
            val filter = IntentFilter(Intent.ACTION_PACKAGE_REPLACED).apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
                addDataSchemeSpecificPart(SETTINGS_PACKAGE, PatternMatcher.PATTERN_LITERAL)
            }
            try {
                ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        if (intent.data?.schemeSpecificPart == SETTINGS_PACKAGE) reconcile(context)
                    }
                }, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Unable to register Settings package observer", e)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun hostSupportsEntry(context: Context): Boolean {
        if (!Build.DEVICE.equals("NX809J", ignoreCase = true)) return false
        val pm = context.packageManager
        return try {
            val host = pm.getApplicationInfo(SETTINGS_PACKAGE, PackageManager.GET_META_DATA)
            val home = pm.resolveActivity(
                Intent(Settings.ACTION_SETTINGS).setPackage(SETTINGS_PACKAGE),
                PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo
            val entry = pm.getActivityInfo(
                ComponentName(context.packageName, context.packageName + ".RomSettingsEntry"), 0
            )
            shouldHideLauncher(
                Build.DEVICE,
                (host.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                host.enabled,
                host.metaData?.getInt(CONTRACT, 0) ?: 0,
                home != null && home.exported && home.enabled &&
                    home.packageName == SETTINGS_PACKAGE && home.applicationInfo.enabled,
                entry.exported && entry.enabled && entry.applicationInfo.enabled
            )
        } catch (e: Exception) {
            // Missing/disabled host, unknown contract, or package visibility failure:
            // fail open to the ordinary launcher, not a hidden/inaccessible app.
            false
        }
    }

    fun reconcile(context: Context) {
        val pm = context.packageManager
        val launcher = ComponentName(context.packageName, context.packageName + ".LauncherActivity")
        val desired = if (hostSupportsEntry(context)) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        }
        try {
            if (pm.getComponentEnabledSetting(launcher) != desired) {
                pm.setComponentEnabledSetting(launcher, desired, PackageManager.DONT_KILL_APP)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to update Toolbox launcher entry", e)
        }
    }
}
