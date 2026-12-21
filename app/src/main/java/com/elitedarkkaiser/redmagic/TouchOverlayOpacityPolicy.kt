package com.elitedarkkaiser.redmagic

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import kotlin.math.pow

/** Shares the Android per-UID obscuring budget across three passive overlays. */
internal object TouchOverlayOpacityPolicy {
    fun perWindowAlpha(maximum: Float, count: Int = 3): Float {
        require(count > 0)
        val limit = if (maximum.isFinite()) maximum.coerceIn(0f, 1f) else 0f
        // Combined opacity = 1 - product(1 - each alpha). Keep a margin.
        return (1.0 - (1.0 - limit.toDouble()).pow(1.0 / count)).toFloat() * 0.9f
    }

    fun customWindowAlpha(context: Context): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 1f
        val maximum = runCatching {
            context.getSystemService(InputManager::class.java)
                ?.maximumObscuringOpacityForTouch ?: 0f
        }.getOrDefault(0f)
        return perWindowAlpha(maximum)
    }
}
