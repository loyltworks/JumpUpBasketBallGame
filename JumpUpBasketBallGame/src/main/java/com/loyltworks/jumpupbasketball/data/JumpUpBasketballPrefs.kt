package com.loyltworks.jumpupbasketball.data

import android.content.Context

internal class JumpUpBasketballPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jub_prefs", Context.MODE_PRIVATE)

    var bestScore: Int
        get() = prefs.getInt("jumpUpBasketballBestScore", 0)
        set(value) = prefs.edit().putInt("jumpUpBasketballBestScore", value).apply()
}
