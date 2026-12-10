package com.weightlossgroupchallenge.app

import android.content.Context
import android.graphics.Color

/**
 * Display preferences: text size + light/dark theme.
 * Device-local (SharedPreferences), not account data — the same account
 * can look different on a phone and a tablet.
 */
object Display {
    var fontScale = 1f
        private set
    var dark = false
        private set

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("wlc_display", Context.MODE_PRIVATE)
        val s = p.getFloat("font_scale", 1f)
        fontScale = if (s in 1f..1.3f) s else 1f
        dark = p.getBoolean("dark", false)
    }

    fun save(ctx: Context, scale: Float, isDark: Boolean) {
        fontScale = scale
        dark = isDark
        ctx.getSharedPreferences("wlc_display", Context.MODE_PRIVATE).edit()
            .putFloat("font_scale", scale)
            .putBoolean("dark", isDark)
            .apply()
    }

    /** Scale a base SP size by the user's text-size setting. */
    fun sp(base: Float): Float = base * fontScale
}

/** Theme colors. Accent is #178a4c on light, brighter #34c47e on dark (web). */
object Theme {
    val bg get() = if (Display.dark) Color.parseColor("#121814") else Color.parseColor("#f6f8f5")
    val surface get() = if (Display.dark) Color.parseColor("#1c2420") else Color.WHITE
    val raised get() = if (Display.dark) Color.parseColor("#232d28") else Color.parseColor("#eef2ed")
    val border get() = if (Display.dark) Color.parseColor("#33413a") else Color.parseColor("#dce3da")
    val text get() = if (Display.dark) Color.parseColor("#e8efea") else Color.parseColor("#182420")
    val muted get() = if (Display.dark) Color.parseColor("#9db0a5") else Color.parseColor("#5d6d62")
    val hint get() = if (Display.dark) Color.parseColor("#7a8a80") else Color.parseColor("#9aa8a0")
    /** Light theme keeps #178a4c; dark theme uses the brighter #34c47e (web). */
    val accent get() = if (Display.dark) Color.parseColor("#34c47e") else Color.parseColor("#178a4c")
    /** Red for a measurement that grew (or any loss-reversal). */
    val danger get() = if (Display.dark) Color.parseColor("#ef5350") else Color.parseColor("#b3261e")
    val accentSoft get() = if (Display.dark) Color.parseColor("#1e3a2b") else Color.parseColor("#e6f4ec")
    val accentText get() = if (Display.dark) Color.parseColor("#7ed6a5") else Color.parseColor("#0f6b39")
    val errorText get() = if (Display.dark) Color.parseColor("#ffb4a8") else Color.parseColor("#b3261e")
    val errorBg get() = if (Display.dark) Color.parseColor("#3a1f1c") else Color.parseColor("#fdecea")
    val bannerBg get() = if (Display.dark) Color.parseColor("#3a2f10") else Color.parseColor("#fff4d6")
    val bannerText get() = if (Display.dark) Color.parseColor("#ffd98a") else Color.parseColor("#6b4e00")
}
