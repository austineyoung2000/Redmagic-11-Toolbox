package com.elitedarkkaiser.redmagic

/** Custom ROM SAR devices report ABS_DISTANCE and SYN alongside the real key edge. */
internal object TriggerInputPolicy {
    enum class Edge { DOWN, UP }

    fun edge(line: String, left: Boolean): Edge? {
        val fields = line.trim().split(Regex("\\s+"))
        val key = if (left) "KEY_F7" else "KEY_F8"
        val index = fields.indexOf("EV_KEY")
        if (index < 0 || fields.getOrNull(index + 1) != key) return null
        return when (fields.getOrNull(index + 2)) {
            "DOWN", "00000001" -> Edge.DOWN
            "UP", "00000000" -> Edge.UP
            else -> null
        }
    }

    /** Equivalent edge filter for the arm64 binary evdev reader (KEY_F7/F8). */
    fun edge(type: Int, code: Int, value: Int, left: Boolean): Edge? {
        if (type != 1 || code != (if (left) 65 else 66)) return null
        return when (value) {
            1 -> Edge.DOWN
            0 -> Edge.UP
            else -> null
        }
    }

    /** HapticFeedback still honors the user's enable switch and trigger safety gates. */
    fun shouldPulse(stock: Boolean, action: String): Boolean =
        !stock || action != "NONE"
}
