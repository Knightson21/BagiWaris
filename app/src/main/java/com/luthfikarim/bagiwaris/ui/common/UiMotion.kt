package com.luthfikarim.bagiwaris.ui.common

import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FormatUtils

/**
 * Tactile micro-interactions & visual motion helpers so every tap, toggle, step transition,
 * and result reveal feels alive, calm, and responsive.
 */
object UiMotion {

    private val decelerate = DecelerateInterpolator(1.8f)
    private val overshoot = OvershootInterpolator(1.6f)

    /**
     * Adds springy press-down scale + subtle haptic feedback without interfering with OnClickListener.
     */
    fun attachPressFeedback(view: View, scaleDown: Float = 0.96f, haptic: Boolean = true) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(scaleDown)
                        .scaleY(scaleDown)
                        .setDuration(90)
                        .setInterpolator(decelerate)
                        .start()
                    if (haptic) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180)
                        .setInterpolator(overshoot)
                        .start()
                }
            }
            false // allow normal click & ripple handling
        }
    }

    /**
     * Pops a counter or selection label briefly when its value changes.
     */
    fun popView(view: View, peakScale: Float = 1.22f) {
        view.animate().cancel()
        view.scaleX = 0.9f
        view.scaleY = 0.9f
        view.animate()
            .scaleX(peakScale)
            .scaleY(peakScale)
            .setDuration(95)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(150)
                    .setInterpolator(overshoot)
                    .start()
            }
            .start()
    }

    /**
     * Gentle staggered fade + slight rise animation for screen children.
     */
    fun animateEntrance(views: List<View>, baseDelayMs: Long = 35L, stepDelayMs: Long = 45L) {
        views.forEachIndexed { index, view ->
            if (view.visibility != View.VISIBLE) return@forEachIndexed
            view.alpha = 0f
            view.translationY = 24f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(baseDelayMs + index * stepDelayMs)
                .setDuration(320)
                .setInterpolator(decelerate)
                .start()
        }
    }

    /**
     * Smoothly animates conditional visibility changes inside a ViewGroup (no abrupt jumps).
     */
    fun beginSmoothTransition(container: ViewGroup, durationMs: Long = 220L) {
        val transition = AutoTransition().apply {
            duration = durationMs
            interpolator = decelerate
        }
        TransitionManager.beginDelayedTransition(container, transition)
    }

    /**
     * Animates a monetary/asset total smoothly from 0 up to the final amount.
     */
    fun animateAmount(
        textView: TextView,
        targetAmount: Double,
        assetType: AssetType,
        durationMs: Long = 650L
    ) {
        if (targetAmount <= 0.0) {
            textView.text = FormatUtils.formatAmount(0.0, assetType)
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = decelerate
            addUpdateListener { anim ->
                val fraction = anim.animatedValue as Float
                val current = targetAmount * fraction
                textView.text = FormatUtils.formatAmount(current, assetType)
            }
        }
        animator.start()
    }
}
