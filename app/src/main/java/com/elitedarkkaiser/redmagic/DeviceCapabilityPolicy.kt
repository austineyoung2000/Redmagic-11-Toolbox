package com.elitedarkkaiser.redmagic

internal object DeviceCapabilityPolicy {
    fun controlsAvailable(detected: Boolean, customNx809j: Boolean, verifiedProbe: Boolean): Boolean =
        detected || (customNx809j && !verifiedProbe)

    fun parsePathProbe(output: String, count: Int): List<Boolean>? {
        val values = mutableMapOf<Int, Boolean>()
        for (line in output.lineSequence()) {
            val match = Regex("^(\\d+)=(0|1)$").matchEntire(line.trim()) ?: continue
            val index = match.groupValues[1].toIntOrNull() ?: return null
            if (index !in 0 until count || values.containsKey(index)) return null
            values[index] = match.groupValues[2] == "1"
        }
        if (values.size != count) return null
        return (0 until count).map { values.getValue(it) }
    }

    fun sliderAvailable(
        supportedModel: Boolean,
        sliderNodeAvailable: Boolean,
        sliderPropertyPresent: Boolean
    ): Boolean {
        return supportedModel ||
            sliderNodeAvailable ||
            sliderPropertyPresent
    }

    fun stockGameSuiteAvailable(
        stockFirmware: Boolean,
        gameSpaceInstalled: Boolean,
        gameAssistInstalled: Boolean
    ): Boolean {
        return stockFirmware &&
            gameSpaceInstalled &&
            gameAssistInstalled
    }
}
