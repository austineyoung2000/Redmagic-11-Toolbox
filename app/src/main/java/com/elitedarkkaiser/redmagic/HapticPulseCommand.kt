package com.elitedarkkaiser.redmagic

internal object HapticPulseCommand {
    fun build(stock: Boolean, duration: Int, gain: Int): String {
        require(duration in 1..1000 && gain in 1..255)
        val base = "/sys/class/leds/zte_vibrator"
        val legacy = "[ -w $base/duration ] && [ -w $base/activate ] && echo $duration > $base/duration"
        val aw = "[ -w $base/duration_aw ] && [ -w $base/activate_aw ] && echo $duration > $base/duration_aw"
        val legacyGain = "echo $gain > $base/gain"
        val dollar = '$'
        // Only fall back before activation; never replay a possibly dispatched pulse.
        // The custom-ROM pulse uses the currently configured gain, as in the
        // physically verified NX809J shell tests, rather than guessing its units.
        val prepare = if (stock)
            "if $legacy && $legacyGain; then node=activate; elif $aw; then node=activate_aw; else exit 1; fi"
        else
            "if $aw; then node=activate_aw; elif $legacy; then node=activate; else exit 1; fi"
        val stop = if (stock) ":"
        else "sleep ${duration / 1000}.${(duration % 1000).toString().padStart(3, '0')}; echo 0 > $base/${dollar}node || exit 1"
        return """
            (
            $prepare
            echo 1 > $base/${dollar}node || exit 1
            $stop
            printf '%s\n' "${dollar}node"
            )
        """.trimIndent()
    }
}
