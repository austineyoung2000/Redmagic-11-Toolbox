package com.elitedarkkaiser.redmagic

/** A preference, not a command to start a daemon. AUTO and BRIDGE prefer the
 * companion on custom ROMs. Stock TGK selection is outside this policy. */
enum class TriggerBackendPreference(val label: String) {
    AUTO("Automatic"),
    BRIDGE("Trigger Bridge"),
    ROM("ROM mapper");

    companion object {
        fun fromKey(key: String?): TriggerBackendPreference =
            entries.firstOrNull { it.name == key } ?: AUTO
    }
}

internal enum class CustomTriggerBackend { BRIDGE, ROM }

internal data class CustomBackendRun<T>(
    val backend: CustomTriggerBackend?,
    val result: T?,
    val failures: List<String>
)

internal sealed interface CustomBackendAttempt<out T> {
    data class Active<T>(val result: T) : CustomBackendAttempt<T>
    data class Failed(val message: String) : CustomBackendAttempt<Nothing>
    data class Blocked(val message: String) : CustomBackendAttempt<Nothing>
}

internal object CustomTriggerBackendPolicy {
    fun candidates(
        preference: TriggerBackendPreference,
        bridgeAvailable: Boolean,
        nativeAvailable: Boolean
    ): List<CustomTriggerBackend> {
        val order = if (preference == TriggerBackendPreference.ROM) {
            listOf(CustomTriggerBackend.ROM, CustomTriggerBackend.BRIDGE)
        } else {
            listOf(CustomTriggerBackend.BRIDGE, CustomTriggerBackend.ROM)
        }
        return order.filter {
            when (it) {
                CustomTriggerBackend.BRIDGE -> bridgeAvailable
                CustomTriggerBackend.ROM -> nativeAvailable
            }
        }
    }

    /**
     * Every failed activation must be cleaned up before another backend may
     * claim ownership. A blocked handoff aborts without attempting another.
     */
    fun <T : Any> activate(
        candidates: List<CustomTriggerBackend>,
        attempt: (CustomTriggerBackend) -> CustomBackendAttempt<T>,
        cleanup: () -> Boolean
    ): CustomBackendRun<T> {
        val failures = mutableListOf<String>()
        for (candidate in candidates) {
            when (val outcome = attempt(candidate)) {
                is CustomBackendAttempt.Active -> return CustomBackendRun(candidate, outcome.result, failures)
                is CustomBackendAttempt.Blocked -> {
                    failures.add(outcome.message)
                    break
                }
                is CustomBackendAttempt.Failed -> {
                    failures.add(outcome.message)
                    if (!cleanup()) {
                        failures.add("Cleanup not verified; fallback cancelled")
                        break
                    }
                }
            }
        }
        return CustomBackendRun(null, null, failures)
    }
}
