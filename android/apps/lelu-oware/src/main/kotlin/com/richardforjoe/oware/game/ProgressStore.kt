package com.richardforjoe.oware.game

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
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * What the player has earned, kept as small files in the app's own folder: Journey stars, and
 * the riddles solved with the daily streak. The iOS app keeps these in UserDefaults under the
 * same names (`journeyStars`, `solvedPuzzleIDs`, `dailyStreak`, `lastDailySolvedDay`).
 *
 * A file that cannot be read (damaged, or written by a newer version) is treated as no file:
 * the player starts again from nothing instead of the app failing.
 */
class ProgressStore(private val folder: File) {
    /** Solved riddles and the streak, which change together. */
    data class Riddles(
        val solvedPuzzleIDs: Set<String> = emptySet(),
        /** Days in a row on which the day's riddle was solved, as of `lastDailySolvedDay`. */
        val dailyStreak: Int = 0,
        /** The day number (see `PuzzleLibrary.dayNumber`) the daily riddle was last solved on. */
        val lastDailySolvedDay: Long? = null,
    )

    private val journeyFile get() = File(folder, "journey.json")
    private val riddlesFile get() = File(folder, "riddles.json")

    /** Stars earned per Journey opponent, by the opponent's id. */
    var journeyStars: Map<String, Int>
        get() {
            val stars = parse(journeyFile)?.get("journeyStars") as? JsonObject ?: return emptyMap()
            return stars.mapNotNull { (id, value) -> (value as? JsonPrimitive)?.intOrNull?.let { id to it } }.toMap()
        }
        set(value) = write(journeyFile, buildJsonObject {
            put("journeyStars", buildJsonObject { value.toSortedMap().forEach { (id, stars) -> put(id, stars) } })
        }.toString())

    var riddles: Riddles
        get() {
            val json = parse(riddlesFile) ?: return Riddles()
            val solved = (json["solvedPuzzleIDs"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf { id -> id.isString }?.content }
            return Riddles(
                solvedPuzzleIDs = solved.toSet(),
                dailyStreak = (json["dailyStreak"] as? JsonPrimitive)?.intOrNull ?: 0,
                lastDailySolvedDay = (json["lastDailySolvedDay"] as? JsonPrimitive)?.longOrNull,
            )
        }
        set(value) = write(riddlesFile, buildJsonObject {
            put("solvedPuzzleIDs", buildJsonArray { value.solvedPuzzleIDs.sorted().forEach { add(JsonPrimitive(it)) } })
            put("dailyStreak", value.dailyStreak)
            value.lastDailySolvedDay?.let { put("lastDailySolvedDay", it) }
        }.toString())

    fun clearJourney() {
        journeyFile.delete()
    }

    /** Everything this store has saved (`resetState`, for tests). */
    fun reset() {
        journeyFile.delete()
        riddlesFile.delete()
    }

    private fun parse(file: File): JsonObject? = try {
        if (file.isFile) Json.parseToJsonElement(file.readText()) as? JsonObject else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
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
            // A full disk loses the save, not the progress shown on screen.
        }
    }
}
