package com.loyltworks.jumpupbasketballgame

import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.loyltworks.jumpupbasketball.JumpUpBasketball

/** Demo host: banner, best score and launch button. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        findViewById<ImageView>(R.id.banner).setImageBitmap(JumpUpBasketball.createBannerBitmap())
            findViewById<android.view.View>(R.id.play).setOnClickListener { JumpUpBasketball.start(this) }
    }

    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.best).text = getString(R.string.best_score, JumpUpBasketball.bestScore(this))
    }
}
