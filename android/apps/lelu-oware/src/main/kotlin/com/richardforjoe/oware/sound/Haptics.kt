package com.richardforjoe.oware.sound

import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Touch you can feel, the twin of the iOS `Haptics.swift`: the same four moments (a seed dropped,
 * a handful picked up, a capture, the end of the game), each with the lightest effect the phone
 * offers (docs/ANDROID.md §7.4).
 *
 * [enabled] is the player's Touch setting, asked each time: nothing is felt while it says no.
 * The effects are the system's own, played through a view, so they need no permission and also
 * follow the phone's own touch-feedback setting.
 *
 * In a composable:
 * `val view = LocalView.current; val haptics = remember(view) { Haptics(view) { settings.touch } }`.
 */
class Haptics internal constructor(
    private val buzzer: Buzzer,
    private val enabled: () -> Boolean,
) {
    constructor(view: View, enabled: () -> Boolean) : this(ViewBuzzer(view), enabled)

    /** What the phone is asked to do: the four moments, the end of the game being felt two ways. */
    internal enum class Effect { SeedDrop, PickUp, Capture, GameWon, GameLost }

    /** What makes the phone move: the view's haptic feedback in the app, a list in the tests. */
    internal fun interface Buzzer {
        fun buzz(effect: Effect)
    }

    /** One seed dropped into a house. */
    fun seedDrop() = feel(Effect.SeedDrop)

    /** A handful lifted out of a house, at the start of a move or mid-sowing. */
    fun pickUp() = feel(Effect.PickUp)

    /** Seeds taken into a store. */
    fun capture() = feel(Effect.Capture)

    /**
     * The game is over. [won] is whether this phone's player won; null when nobody here won or
     * lost (a shared board, a draw), which feels like a win, as on iOS.
     */
    fun gameOver(won: Boolean?) = feel(if (won == false) Effect.GameLost else Effect.GameWon)

    private fun feel(effect: Effect) {
        if (enabled()) buzzer.buzz(effect)
    }
}

private class ViewBuzzer(private val view: View) : Haptics.Buzzer {
    /**
     * A phone whose motor can only buzz at one strength gets nothing for seed drops: a buzz for
     * each of twenty seeds is not a seed landing.
     */
    private val fine: Boolean = run {
        @Suppress("DEPRECATION")
        val vibrator = view.context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator?.hasVibrator() == true && vibrator.hasAmplitudeControl()
    }

    override fun buzz(effect: Haptics.Effect) {
        val feedback = when (effect) {
            Haptics.Effect.SeedDrop -> when {
                !fine -> return
                Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                Build.VERSION.SDK_INT >= 27 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
            Haptics.Effect.PickUp -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            Haptics.Effect.Capture -> HapticFeedbackConstants.CONTEXT_CLICK
            Haptics.Effect.GameWon -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
            Haptics.Effect.GameLost -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(feedback)
    }
}
