package com.loyltworks.jumpupbasketball

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.loyltworks.jumpupbasketball.data.JumpUpBasketballPrefs
import com.loyltworks.jumpupbasketball.ui.JumpUpBasketballActivity
import com.loyltworks.jumpupbasketball.view.renderJumpUpBasketballBanner

/** Public entry point of the library. */
object JumpUpBasketball {
    /** Opens the game. It works fully offline. */
    fun start(context: Context) {
        context.startActivity(Intent(context, JumpUpBasketballActivity::class.java))
    }

    fun bestScore(context: Context): Int = JumpUpBasketballPrefs(context).bestScore

    /** 1152 x 456 banner for a game list. */
    fun createBannerBitmap(): Bitmap = renderJumpUpBasketballBanner()
}
