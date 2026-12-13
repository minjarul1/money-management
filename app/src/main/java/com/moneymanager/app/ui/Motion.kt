package com.moneymanager.app.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.AnimationSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LayoutAnimationController
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.animation.TranslateAnimation
import android.widget.ProgressBar
import android.widget.TextView
import com.moneymanager.app.R

/**
 * The app's motion vocabulary, built on Android's own animation framework (no libraries).
 * Every effect is skipped when the phone's "Remove animations" setting is on.
 */
object Motion {
    /** Material "emphasized decelerate": things arrive quickly and settle softly. */
    private val SETTLE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    private fun enabled() = ValueAnimator.areAnimatorsEnabled()

    /** Counts a money figure from the last shown value to [to]; e.g. ৳ 0 → ৳ 12,450. */
    fun countUp(view: TextView, to: Double, format: (Double) -> String) {
        val from = (view.getTag(R.id.motion_value) as? Double) ?: 0.0
        view.setTag(R.id.motion_value, to)
        (view.getTag(R.id.motion_anim) as? ValueAnimator)?.cancel()
        if (!enabled() || from == to) { view.text = format(to); return }
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            interpolator = SETTLE
            addUpdateListener { view.text = format(from + (to - from) * it.animatedFraction) }
        }
        view.setTag(R.id.motion_anim, anim)
        anim.start()
    }

    /** Header text arriving: a short fade and rise. */
    fun rise(view: View, delay: Long = 0) {
        if (!enabled()) return
        view.alpha = 0f
        view.translationY = view.resources.displayMetrics.density * 8
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(380).setInterpolator(SETTLE).start()
    }

    /** List rows slide in one after another the next time the list lays out. */
    fun stagger(list: ViewGroup) {
        if (!enabled()) return
        val d = list.resources.displayMetrics.density
        val set = AnimationSet(true).apply {
            addAnimation(AlphaAnimation(0f, 1f))
            addAnimation(TranslateAnimation(0f, 0f, 18 * d, 0f))
            duration = 360
            interpolator = DecelerateInterpolator(2f)
        }
        list.layoutAnimation = LayoutAnimationController(set, 0.12f)
        list.scheduleLayoutAnimation()
    }

    /** The + button pops in with a little overshoot, or shrinks away. */
    fun pop(view: View, show: Boolean) {
        view.animate().cancel()
        if (!enabled()) { view.visibility = if (show) View.VISIBLE else View.GONE; return }
        if (show) {
            if (view.visibility == View.VISIBLE && view.scaleX == 1f) return
            view.visibility = View.VISIBLE
            view.scaleX = 0f; view.scaleY = 0f; view.rotation = -90f
            view.animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(120).setDuration(420)
                .setInterpolator(OvershootInterpolator(2.2f)).withEndAction(null).start()
        } else if (view.visibility == View.VISIBLE) {
            view.animate().scaleX(0f).scaleY(0f).setStartDelay(0).setDuration(160)
                .withEndAction { view.visibility = View.GONE }.start()
        }
    }

    /** Playful bounce for a tapped tab icon. */
    fun bounce(view: View) {
        if (!enabled()) return
        view.scaleX = 0.7f; view.scaleY = 0.7f
        view.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(OvershootInterpolator(3f)).start()
    }

    /** A quick spin, e.g. the + button when tapped. */
    fun spin(view: View) {
        if (!enabled()) return
        view.animate().rotationBy(90f).setDuration(260).setInterpolator(OvershootInterpolator()).start()
    }

    /** Fills a progress bar from empty (or from where it is) to [value]. */
    fun fill(bar: ProgressBar, value: Int, delay: Long = 150) {
        if (!enabled()) { bar.progress = value; return }
        ObjectAnimator.ofInt(bar, "progress", 0, value).apply {
            duration = 900
            startDelay = delay
            interpolator = SETTLE
            start()
        }
    }

    /** Gentle shake for a field with a mistake. */
    fun shake(view: View) {
        if (!enabled()) return
        val d = view.resources.displayMetrics.density
        ObjectAnimator.ofFloat(view, "translationX", 0f, 10 * d, -8 * d, 6 * d, -4 * d, 0f).setDuration(380).start()
    }
}
