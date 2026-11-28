package com.richardforjoe.oware.sound

import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.Player
import kotlin.random.Random

/**
 * What each step of a move sounds and feels like, exactly as the iOS `BoardScene.play` has it.
 * The screen that shows a move calls [on] as it shows each event, and [gameOver] once the last
 * picture is up and the game has ended. Either of [sound] and [haptics] may be left out.
 */
class MoveFeedback(
    private val sound: SoundPlayer?,
    private val haptics: Haptics?,
    private val random: Random = Random.Default,
) {
    fun on(event: MoveEvent) {
        when (event) {
            // A handful scooped out; a little quieter when it is a relay scoop mid-sowing.
            is MoveEvent.PickUp -> {
                sound?.play(SoundPlayer.Sound.PickUp, 0.8f)
                haptics?.pickUp()
            }
            is MoveEvent.Relay -> {
                sound?.play(SoundPlayer.Sound.PickUp, 0.7f)
                haptics?.pickUp()
            }
            // A seed on bare wood ticks, a seed on other seeds clacks; never twice at the same level.
            is MoveEvent.Sow -> {
                sound?.play(if (event.count > 1) SoundPlayer.Sound.Clack else SoundPlayer.Sound.Tick, 0.55f + random.nextFloat() * 0.3f)
                haptics?.seedDrop()
            }
            is MoveEvent.Capture -> {
                sound?.play(SoundPlayer.Sound.Capture)
                haptics?.capture()
            }
            // Silent on iOS too: the origin skipped, a forfeited grand slam, a sweep, the end of a round.
            is MoveEvent.SkipOrigin, is MoveEvent.GrandSlamForfeited, is MoveEvent.Sweep, is MoveEvent.RoundOver, is MoveEvent.GameOver -> Unit
        }
    }

    /** The end of the game. [humanSide] is this phone's player's side against the computer; null at a shared board. */
    fun gameOver(outcome: GameOutcome, humanSide: Player?) {
        val (end, volume) = SoundPlayer.endSound(outcome, humanSide)
        sound?.play(end, volume)
        haptics?.gameOver(won = outcome.winner?.let { winner -> humanSide?.let { winner == it } })
    }
}
