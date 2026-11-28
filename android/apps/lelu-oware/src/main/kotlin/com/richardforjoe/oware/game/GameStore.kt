package com.richardforjoe.oware.game

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * The game in progress and the player's choices (rules, level), kept as small files in the app's
 * own folder. A file that cannot be read (damaged, or written by a newer version) is treated as
 * no file: the app opens on Home instead of failing.
 */
class GameStore(private val folder: File) {
    private val gameFile get() = File(folder, "game.json")
    private val rulesFile get() = File(folder, "rules.txt")
    private val levelFile get() = File(folder, "level.txt")

    /**
     * Written as `{"mode": …, "match": …}`. The match is the same JSON a phone sends another
     * (`OwareMatch.encoded`), so it is checked against the rules when it is read back.
     */
    fun save(game: SavedGame) {
        val mode = game.mode
        val text = buildJsonObject {
            put("mode", buildJsonObject {
                when (mode) {
                    GameMode.PassAndPlay -> put("kind", "passAndPlay")
                    is GameMode.VersusAI -> {
                        put("kind", "versusAI")
                        put("difficulty", mode.difficulty.rawValue)
                        put("personality", mode.personality.name)
                        put("humanPlays", mode.humanPlays.rawValue)
                    }
                }
            })
            put("aiSeed", game.aiSeed.toString())
            put("match", Json.parseToJsonElement(game.match.encoded()))
        }.toString()
        write(gameFile, text)
    }

    /** The saved game, whether or not it has ended. */
    fun load(): SavedGame? {
        val text = read(gameFile) ?: return null
        return try {
            val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
            val match = OwareMatch.decode((root["match"] ?: return null).toString())
            val mode = mode(root["mode"] as? JsonObject ?: return null) ?: return null
            val seed = (root["aiSeed"] as? JsonPrimitive)?.content?.toULongOrNull() ?: 0uL
            SavedGame(match, mode, seed)
        } catch (_: OwareMatch.Refused) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    private fun mode(json: JsonObject): GameMode? {
        fun int(key: String) = (json[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
        return when ((json["kind"] as? JsonPrimitive)?.content) {
            "passAndPlay" -> GameMode.PassAndPlay
            "versusAI" -> GameMode.VersusAI(
                difficulty = Difficulty.fromRawValue(int("difficulty") ?: return null) ?: return null,
                personality = Personality.all.firstOrNull { it.name == (json["personality"] as? JsonPrimitive)?.content } ?: Personality.balanced,
                humanPlays = Player.fromRawValue(int("humanPlays") ?: 0) ?: return null,
            )
            else -> null   // a way of playing a newer version added
        }
    }

    fun clear() {
        gameFile.delete()
    }

    var variant: RuleSet.Variant
        get() = read(rulesFile)?.trim()?.let { RuleSet.Variant.fromRawValue(it) } ?: RuleSet.Variant.Abapa
        set(value) = write(rulesFile, value.rawValue)

    /** The level chosen on Home. Novice until one is chosen, as on iOS. */
    var difficulty: Difficulty
        get() = read(levelFile)?.trim()?.toIntOrNull()?.let { Difficulty.fromRawValue(it) }?.menuLevel ?: Difficulty.Beginner
        set(value) = write(levelFile, value.rawValue.toString())

    /** Everything this app has saved (`resetState`, for tests). */
    fun reset() {
        gameFile.delete()
        rulesFile.delete()
        levelFile.delete()
    }

    private fun read(file: File): String? = try {
        if (file.isFile) file.readText() else null
    } catch (_: IOException) {
        null
    }

    /** Written beside the file and moved into place, so a crash half-way never leaves half a file. */
    private fun write(file: File, text: String) {
        try {
            folder.mkdirs()
            val draft = File(folder, file.name + ".new")
            draft.writeText(text)
            if (!draft.renameTo(file)) {
                file.delete()
                draft.renameTo(file)
            }
        } catch (_: IOException) {
            // A full disk loses the save, not the game being played.
        }
    }
}
