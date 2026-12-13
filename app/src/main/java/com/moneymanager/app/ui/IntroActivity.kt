package com.moneymanager.app.ui

import android.animation.ValueAnimator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.online.Online

/**
 * Opening screen: the violet folder opens and its papers spring out (FolderView), then the app opens
 * (first run asks Offline or Online; Online opens the sign-in screen if needed). Tap anywhere to skip; skipped entirely
 * when the phone's "Remove animations" setting is on.
 */
class IntroActivity : BaseActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private var left = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ValueAnimator.areAnimatorsEnabled()) { next(); return }
        setContentView(R.layout.activity_intro)
        val root = findViewById<View>(R.id.introRoot)
        edgeToEdge(root, root, root)
        root.setOnClickListener { next() }

        val folder = findViewById<FolderView>(R.id.introFolder)
        folder.scale = 1.5f
        folder.color = getColor(R.color.folder_flap)
        folder.isClickable = false
        folder.papers = listOf(
            FolderView.Paper("+৳", getString(R.string.intro_in), getColor(R.color.money_in)),
            FolderView.Paper("−৳", getString(R.string.intro_out), getColor(R.color.money_out)),
            FolderView.Paper(getString(R.string.intro_loans), null, getColor(R.color.primary)),
        )
        ui.postDelayed({ folder.setOpen(true) }, 250)
        listOf(R.id.introName to 520L, R.id.introTag to 640L).forEach { (id, delay) ->
            findViewById<TextView>(id).apply {
                translationY = 24 * resources.displayMetrics.density
                animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(420)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
            }
        }
        ui.postDelayed({ next() }, 1500)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun next() {
        if (left) return
        left = true
        startActivity(Online.afterIntro(this))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }
}
