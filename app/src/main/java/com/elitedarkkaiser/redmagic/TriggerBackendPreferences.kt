package com.elitedarkkaiser.redmagic

import android.content.Context

/** Kept separate from the mapping JSON so saved coordinates/layouts are untouched. */
object TriggerBackendPreferences {
    private const val PREFS = "trigger_backend_preferences"
    private const val GLOBAL = "global"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun global(context: Context): TriggerBackendPreference =
        TriggerBackendPreference.fromKey(prefs(context).getString(GLOBAL, null))

    fun setGlobal(context: Context, value: TriggerBackendPreference) {
        prefs(context).edit().putString(GLOBAL, value.name).apply()
    }

    fun gameOverride(context: Context, packageName: String): TriggerBackendPreference? =
        prefs(context).getString("game:$packageName", null)?.let {
            TriggerBackendPreference.entries.firstOrNull { value -> value.name == it }
        }

    fun setGameOverride(context: Context, packageName: String, value: TriggerBackendPreference?) {
        prefs(context).edit().apply {
            if (value == null) remove("game:$packageName")
            else putString("game:$packageName", value.name)
        }.apply()
    }

    fun effective(context: Context, packageName: String): TriggerBackendPreference =
        if (DeviceCompatibility.isStockRedmagicFirmware()) TriggerBackendPreference.AUTO
        else gameOverride(context, packageName) ?: global(context)
}
