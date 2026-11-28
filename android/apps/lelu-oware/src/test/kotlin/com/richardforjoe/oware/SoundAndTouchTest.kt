package com.richardforjoe.oware

import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.sound.Haptics
import com.richardforjoe.oware.sound.MoveFeedback
import com.richardforjoe.oware.sound.SoundPlayer
import com.richardforjoe.oware.sound.SoundPlayer.Sound
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which sound and which touch belong to which moment, and that Off means nothing at all. */
class SoundAndTouchTest {
    private class Heard : SoundPlayer.Voice {
        val played = mutableListOf<Triple<Sound, Int, Float>>()
        var released = false
        override fun play(sound: Sound, take: Int, volume: Float) {
            played += Triple(sound, take, volume)
        }
        override fun release() {
            released = true
        }
    }

    private val anyReason = GameEndReason.entries.first()

    @Test
    fun `nothing plays and nothing is felt while the setting is off, and both come back with it`() {
        var on = false
        val heard = Heard()
        val felt = mutableListOf<Haptics.Effect>()
        val feedback = MoveFeedback(SoundPlayer(heard, { on }), Haptics({ felt += it }, { on }))
        val events = listOf(MoveEvent.PickUp(0, 4), MoveEvent.Sow(1, 1), MoveEvent.Capture(7, 3, Player.South))
        events.forEach(feedback::on)
        feedback.gameOver(GameOutcome.Win(Player.South, anyReason), humanSide = null)
        assertEquals(emptyList(), heard.played)
        assertEquals(emptyList(), felt)

        on = true
        events.forEach(feedback::on)
        assertEquals(listOf(Sound.PickUp, Sound.Tick, Sound.Capture), heard.played.map { it.first })
        assertEquals(listOf(Haptics.Effect.PickUp, Haptics.Effect.SeedDrop, Haptics.Effect.Capture), felt)
    }

    @Test
    fun `each step of a move has the sound, level and touch the iOS board gives it`() {
        val heard = Heard()
        val felt = mutableListOf<Haptics.Effect>()
        val feedback = MoveFeedback(SoundPlayer(heard, { true }), Haptics({ felt += it }, { true }), Random(7))
        feedback.on(MoveEvent.PickUp(2, 5))
        feedback.on(MoveEvent.Sow(3, 1))       // onto bare wood
        feedback.on(MoveEvent.Sow(4, 6))       // onto other seeds
        feedback.on(MoveEvent.Relay(4, 6))
        feedback.on(MoveEvent.Capture(8, 2, Player.South))
        feedback.on(MoveEvent.SkipOrigin(2))
        feedback.on(MoveEvent.Sweep(Player.North, 9))
        feedback.on(MoveEvent.GameOver(GameOutcome.Draw(anyReason)))

        assertEquals(listOf(Sound.PickUp, Sound.Tick, Sound.Clack, Sound.PickUp, Sound.Capture), heard.played.map { it.first })
        assertEquals(0.8f, heard.played[0].third)
        assertTrue(heard.played[1].third in 0.55f..0.85f && heard.played[2].third in 0.55f..0.85f, "a seed drops at 55 to 85 %")
        assertEquals(0.7f, heard.played[3].third)
        assertEquals(1f, heard.played[4].third)
        assertEquals(listOf(Haptics.Effect.PickUp, Haptics.Effect.SeedDrop, Haptics.Effect.SeedDrop, Haptics.Effect.PickUp, Haptics.Effect.Capture), felt)
    }

    @Test
    fun `the end of a game sounds like a win unless the computer won, and a draw is quieter`() {
        val south = GameOutcome.Win(Player.South, anyReason)
        assertEquals(Sound.Win to 1f, SoundPlayer.endSound(south, humanSide = null))
        assertEquals(Sound.Win to 1f, SoundPlayer.endSound(south, humanSide = Player.South))
        assertEquals(Sound.Lose to 1f, SoundPlayer.endSound(south, humanSide = Player.North))
        assertEquals(Sound.Win to 0.6f, SoundPlayer.endSound(GameOutcome.Draw(anyReason), humanSide = Player.South))

        val felt = mutableListOf<Haptics.Effect>()
        val feedback = MoveFeedback(null, Haptics({ felt += it }, { true }))
        feedback.gameOver(south, humanSide = Player.South)
        feedback.gameOver(south, humanSide = Player.North)
        feedback.gameOver(south, humanSide = null)
        feedback.gameOver(GameOutcome.Draw(anyReason), humanSide = Player.South)
        assertEquals(listOf(Haptics.Effect.GameWon, Haptics.Effect.GameLost, Haptics.Effect.GameWon, Haptics.Effect.GameWon), felt)
    }

    @Test
    fun `a sound is one of its takes, its level is kept between nothing and full, and release lets go`() {
        val heard = Heard()
        val player = SoundPlayer(heard, { true }, Random(3))
        repeat(40) { player.play(Sound.Tick) }
        player.play(Sound.Win, volume = 3f)
        player.play(Sound.Lose, volume = -1f)
        assertEquals(setOf(0, 1, 2, 3), heard.played.filter { it.first == Sound.Tick }.map { it.second }.toSet())
        assertEquals(listOf(Triple(Sound.Win, 0, 1f), Triple(Sound.Lose, 0, 0f)), heard.played.takeLast(2))
        player.release()
        assertTrue(heard.released)
    }

    /** `scripts/render-oware-sounds.swift` writes one file for every take of every sound. */
    @Test
    fun `every take of every sound has its file`() {
        val raw = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "android/apps/lelu-oware/src/main/res/raw") }.first { it.isDirectory }
        val names = mapOf(Sound.Tick to "tick", Sound.Clack to "clack", Sound.PickUp to "pick_up", Sound.Capture to "capture", Sound.Win to "win", Sound.Lose to "lose")
        val expected = Sound.entries.flatMap { sound ->
            if (sound.takes == 1) listOf(names.getValue(sound)) else (1..sound.takes).map { "${names.getValue(sound)}_$it" }
        }.toSet()
        assertEquals(expected, raw.listFiles().orEmpty().map { it.nameWithoutExtension }.toSet())
    }

    @Test
    fun `a real move is heard as one pick-up and a click for every seed`() {
        val result = GameState.initial().applying(Move(Player.South, 2))
        val heard = Heard()
        val feedback = MoveFeedback(SoundPlayer(heard, { true }), null)
        result.events.forEach(feedback::on)
        assertEquals(Sound.PickUp, heard.played.first().first)
        assertEquals(1 + result.events.count { it is MoveEvent.Sow }, heard.played.size)
        assertTrue(heard.played.drop(1).all { it.first == Sound.Clack }, "every seed lands on other seeds at the start")
    }
}
