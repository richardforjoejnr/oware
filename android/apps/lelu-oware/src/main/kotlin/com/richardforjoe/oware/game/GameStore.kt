package com.richardforjoe.oware.game

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import java.io.File
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * The game in progress, kept as a small file in the app's own folder (the player's choices are
 * in `AppSettings`). A file that cannot be read (damaged, or written by a newer version) is treated as
 * no file: the app opens on Home instead of failing.
 */
class GameStore(private val folder: File) {
    private val gameFile get() = File(folder, "game.json")

    /**
     * Written as `{"mode": …, "match": …}`. The match is the same JSON a phone sends another
     * (`OwareMatch.encoded`), so it is checked against the rules when it is read back. A game the
     * players stopped by agreement also has `"stops"` (`SavedGame.stops`).
     */
    fun save(game: SavedGame) {
        val mode = game.mode
        // A game on two phones is not kept here: `OnlineSaves` keeps it, with its seat.
        if (mode is GameMode.Remote) return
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
                    is GameMode.JourneyMatch -> {
                        put("kind", "journey")
                        put("chapter", mode.chapter)
                        put("opponent", mode.opponent)
                    }
                    is GameMode.Remote -> Unit
                }
            })
            put("aiSeed", game.aiSeed.toString())
            put("match", Json.parseToJsonElement(game.match.encoded()))
            if (game.stops.isNotEmpty()) put("stops", buildJsonArray { game.stops.forEach { add(JsonPrimitive(it)) } })
        }.toString()
        write(gameFile, text)
    }

    /** The saved game, whether or not it has ended. */
    fun load(): SavedGame? {
        val text = read(gameFile) ?: return null
        return try {
            val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
            val mode = mode(root["mode"] as? JsonObject ?: return null) ?: return null
            val seed = (root["aiSeed"] as? JsonPrimitive)?.content?.toULongOrNull() ?: 0uL
            val stops = (root["stops"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.takeIf { stop -> !stop.isString }?.intOrNull ?: return null }
            if (stops.isEmpty()) return SavedGame(OwareMatch.decode((root["match"] ?: return null).toString()), mode, seed)
            stopped(root["match"] as? JsonObject ?: return null, mode, seed, stops)
        } catch (_: OwareMatch.Refused) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    /**
     * A game with stops in it. The match's own check replays the houses with no stops, which is
     * not this game, so the match is read without its houses and the whole game, stops and all,
     * is then replayed through the rules here. Anything they do not allow is no save.
     */
    private fun stopped(json: JsonObject, mode: GameMode, seed: ULong, stops: List<Int>): SavedGame? {
        val houses = (json["houses"] as? JsonArray ?: return null).map { (it as? JsonPrimitive)?.takeIf { house -> !house.isString }?.intOrNull ?: return null }
        if (stops.size > MAX_STOPS || stops != stops.sorted() || stops.any { it !in 0..houses.size }) return null
        val opening = OwareMatch.decode(JsonObject(json + ("houses" to JsonArray(emptyList()))).toString())
        val game = SavedGame(opening.copy(houses = houses), mode, seed, stops)
        return try {
            // A stop after the game ended changes nothing and was never made by this app.
            if (game.positions().dropLast(1).any { it.isOver }) null else game
        } catch (_: MoveException) {
            null
        } catch (_: IllegalArgumentException) {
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
            "journey" -> GameMode.JourneyMatch(int("chapter") ?: return null, int("opponent") ?: return null)
                .takeIf { it.journeyOpponent != null }   // an opponent a newer version added
            else -> null   // a way of playing a newer version added
        }
    }

    fun clear() {
        gameFile.delete()
    }

    private companion object {
        /** More stops than any game has: Nam-Nam ends after 20 rounds. */
        const val MAX_STOPS = 64
    }

    /** Everything this app has saved (`resetState`, for tests). */
    fun reset() {
        gameFile.delete()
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
