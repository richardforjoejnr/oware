package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * The player's preferences, kept in one small file so they survive the app being closed. The
 * twin of the iOS `AppSettings`: the same choices with the same starting values.
 *
 * `testMode` is on when a test starts the app with `fastAnimations`: moves are shown at once and
 * there is no sound or touch, whatever is saved, and nothing a test does is written over the
 * player's own choices in memory.
 */
class AppSettings(private val folder: File, val testMode: Boolean = false, variantOverride: RuleSet.Variant? = null) {
    enum class AnimationSpeed(val rawValue: Double, val label: String) {
        Slow(0.7, "Slow"), Normal(1.0, "Normal"), Fast(1.6, "Fast"), Instant(100.0, "Instant");

        companion object {
            fun fromRawValue(value: Double): AnimationSpeed? = entries.firstOrNull { it.rawValue == value }
        }
    }

    private val file get() = File(folder, "settings.json")
    private val saved: JsonObject = read()

    private fun bool(key: String, otherwise: Boolean) = (saved[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: otherwise

    var animationSpeed: AnimationSpeed by mutableStateOf(
        (saved["animationSpeed"] as? JsonPrimitive)?.doubleOrNull?.let { AnimationSpeed.fromRawValue(it) } ?: AnimationSpeed.Normal,
    )
        private set
    var hapticsEnabled: Boolean by mutableStateOf(bool("hapticsEnabled", true))
        private set
    var soundEnabled: Boolean by mutableStateOf(bool("soundEnabled", true))
        private set

    /**
     * House names (A1…B6) and the seed count by each house, in ordinary games. Off to begin with:
     * the seeds themselves show the count, and TalkBack reads each house's name and count either way.
     */
    var showHouseLabels: Boolean by mutableStateOf(bool("showHouseLabels", false))
        private set

    /** The rules for new games. Nam-Nam to begin with, as on iOS. */
    var variant: RuleSet.Variant by mutableStateOf(
        variantOverride ?: (saved["rulesVariant"] as? JsonPrimitive)?.content?.let { RuleSet.Variant.fromRawValue(it) } ?: RuleSet.Variant.NamNam,
    )
        private set

    /** The level chosen on Home. Novice until one is chosen. */
    var difficulty: Difficulty by mutableStateOf(
        (saved["preferredDifficulty"] as? JsonPrimitive)?.intOrNull?.let { Difficulty.fromRawValue(it) }?.menuLevel ?: Difficulty.Beginner,
    )
        private set

    fun chooseAnimationSpeed(value: AnimationSpeed) { animationSpeed = value; write() }
    fun chooseHaptics(on: Boolean) { hapticsEnabled = on; write() }
    fun chooseSound(on: Boolean) { soundEnabled = on; write() }
    fun chooseHouseLabels(on: Boolean) { showHouseLabels = on; write() }
    fun chooseVariant(value: RuleSet.Variant) { variant = value; write() }
    fun chooseDifficulty(value: Difficulty) { difficulty = value.menuLevel; write() }

    val rules: RuleSet get() = RuleSet(variant = variant)

    /** How many times faster than Normal the sowing is shown; a test always gets Instant. */
    val effectiveSpeed: Double get() = if (testMode) AnimationSpeed.Instant.rawValue else animationSpeed.rawValue

    /** Whether moves are shown at once, with no steps. */
    val instantMoves: Boolean get() = effectiveSpeed >= AnimationSpeed.Instant.rawValue
    val effectiveSound: Boolean get() = soundEnabled && !testMode
    val effectiveHaptics: Boolean get() = hapticsEnabled && !testMode

    /** Whether the board writes names and counts: when the player asked, or the screen needs them. */
    fun labelsHouses(required: Boolean): Boolean = showHouseLabels || required

    /** Forget every choice (`resetState`, for tests). */
    fun reset() {
        file.delete()
    }

    private fun read(): JsonObject = try {
        if (file.isFile) Json.parseToJsonElement(file.readText()) as? JsonObject ?: JsonObject(emptyMap()) else JsonObject(emptyMap())
    } catch (_: IOException) {
        JsonObject(emptyMap())
    } catch (_: SerializationException) {
        JsonObject(emptyMap())
    }

    private fun write() {
        val text = buildJsonObject {
            put("animationSpeed", animationSpeed.rawValue)
            put("hapticsEnabled", hapticsEnabled)
            put("soundEnabled", soundEnabled)
            put("showHouseLabels", showHouseLabels)
            put("rulesVariant", variant.rawValue)
            put("preferredDifficulty", difficulty.rawValue)
        }.toString()
        try {
            folder.mkdirs()
            val draft = File(folder, file.name + ".new")
            draft.writeText(text)
            if (!draft.renameTo(file)) {
                file.delete()
                draft.renameTo(file)
            }
        } catch (_: IOException) {
            // A full disk loses the choice, not the game.
        }
    }
}
