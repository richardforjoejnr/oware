package com.richardforjoe.oware.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.richardforjoe.oware.R
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.Player
import java.util.Collections
import kotlin.random.Random

/**
 * The board's sounds, the twin of the iOS `SoundPlayer.swift`: the same six sounds under the same
 * names, played from files rendered from the very buffers the iOS app builds in memory
 * (`scripts/render-oware-sounds.swift` writes them into `res/raw`). When recorded
 * sounds replace them, both apps take the same files and no caller changes.
 *
 * [enabled] is the player's Sound setting, asked each time: nothing plays while it says no.
 * Sounds follow the phone's media volume and mix with the player's own music.
 *
 * Make one for the game screen and [release] it when the screen goes.
 */
class SoundPlayer internal constructor(
    private val voice: Voice,
    private val enabled: () -> Boolean,
    private val random: Random = Random.Default,
) {
    constructor(context: Context, enabled: () -> Boolean) : this(SoundPoolVoice(context.applicationContext), enabled)

    /**
     * [Tick]: a seed landing on bare wood. [Clack]: a seed landing on other seeds. [PickUp]: a
     * handful scooped out. [Capture]: seeds tipped into the trough. [Win] / [Lose]: two notes.
     * [takes] is how many detuned takes of the sound there are, so a sowing never repeats one click.
     */
    enum class Sound(val takes: Int) { Tick(4), Clack(4), PickUp(4), Capture(4), Win(1), Lose(1) }

    /** What makes the noise: a `SoundPool` in the app, a list in the tests. */
    internal interface Voice {
        fun play(sound: Sound, take: Int, volume: Float)
        fun release()
    }

    /** Plays one take of [sound], picked at random. [volume] is 0 … 1 of the media volume. */
    fun play(sound: Sound, volume: Float = 1f) {
        if (!enabled()) return
        voice.play(sound, random.nextInt(sound.takes), volume.coerceIn(0f, 1f))
    }

    /** Lets the sounds go. Call when the game screen leaves; nothing plays afterwards. */
    fun release() = voice.release()

    companion object {
        /**
         * What a finished game sounds like, as on iOS (`BoardScene.endSound`): the win sound for a
         * win at a shared board or against the computer, the losing one when the computer wins,
         * and a quieter win for a draw. [humanSide] is null when two people share the board.
         */
        fun endSound(outcome: GameOutcome, humanSide: Player?): Pair<Sound, Float> = when (outcome) {
            is GameOutcome.Win -> if (humanSide != null && outcome.player != humanSide) Sound.Lose to 1f else Sound.Win to 1f
            is GameOutcome.Draw -> Sound.Win to 0.6f
        }
    }
}

/** Six sounds at once at most, as the iOS player has six voices. Loaded when made, so the first click is not late. */
private class SoundPoolVoice(context: Context) : SoundPlayer.Voice {
    private val pool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            // A game's sounds: the media volume, never the ringer's.
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        )
        .build()

    /** Ids of the takes that have finished loading; a take still loading is skipped, not waited for. */
    private val ready: MutableSet<Int> = Collections.synchronizedSet(mutableSetOf())
    private val loaded: Map<SoundPlayer.Sound, List<Int>>

    @Volatile
    private var released = false

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
        val files = mapOf(
            SoundPlayer.Sound.Tick to listOf(R.raw.tick_1, R.raw.tick_2, R.raw.tick_3, R.raw.tick_4),
            SoundPlayer.Sound.Clack to listOf(R.raw.clack_1, R.raw.clack_2, R.raw.clack_3, R.raw.clack_4),
            SoundPlayer.Sound.PickUp to listOf(R.raw.pick_up_1, R.raw.pick_up_2, R.raw.pick_up_3, R.raw.pick_up_4),
            SoundPlayer.Sound.Capture to listOf(R.raw.capture_1, R.raw.capture_2, R.raw.capture_3, R.raw.capture_4),
            SoundPlayer.Sound.Win to listOf(R.raw.win),
            SoundPlayer.Sound.Lose to listOf(R.raw.lose),
        )
        loaded = files.mapValues { (_, takes) -> takes.map { pool.load(context, it, 1) } }
    }

    override fun play(sound: SoundPlayer.Sound, take: Int, volume: Float) {
        if (released) return
        val id = loaded.getValue(sound)[take]
        if (id in ready) pool.play(id, volume, volume, 1, 0, 1f)
    }

    override fun release() {
        if (released) return
        released = true
        pool.release()
    }
}
