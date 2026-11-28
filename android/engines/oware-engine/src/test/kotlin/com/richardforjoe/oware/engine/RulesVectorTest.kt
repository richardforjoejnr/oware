package com.richardforjoe.oware.engine

import com.richardforjoe.oware.engine.Vectors.at
import com.richardforjoe.oware.engine.Vectors.flag
import com.richardforjoe.oware.engine.Vectors.isNull
import com.richardforjoe.oware.engine.Vectors.list
import com.richardforjoe.oware.engine.Vectors.number
import com.richardforjoe.oware.engine.Vectors.numbers
import com.richardforjoe.oware.engine.Vectors.playing
import com.richardforjoe.oware.engine.Vectors.text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The Kotlin engine against shared/vectors/oware, the files the Swift engine writes and is tested
 * against (`RulesVectorTests.swift`). If one of these fails, the two engines disagree about the
 * rules: fix the Kotlin engine. The files are never edited to make a test pass.
 */
class RulesVectorTest {
    // region positions.json

    @Test
    fun `every position gives the moves and results the file says`() {
        val cases = Vectors.read("positions.json").list("cases")
        assertTrue(cases.size >= 30, "positions.json has its cases")
        for (entry in cases) {
            val name = entry.text("name")
            val state = Vectors.state(entry.at("state"), Vectors.rules(entry.at("rules")))
            assertEquals(entry.at("state"), Vectors.json(state), "$name: the state, read and written back")
            assertEquals(entry.text("fingerprint"), state.fingerprint, "$name: the fingerprint")
            assertEquals(entry.numbers("legalHouses"), state.legalMoves().map { it.absoluteIndex }, "$name: legal houses")

            val after = entry.at("after").jsonObject
            val refused = entry.at("refused").jsonObject
            assertEquals(GameState.HOUSE_COUNT, after.size + refused.size, "$name: every house is accounted for")
            for (house in 0 until GameState.HOUSE_COUNT) {
                val played = state.playing(house)
                val result = played.getOrNull()
                if (result != null) {
                    val expected = after[house.toString()] ?: fail("$name, house $house: played, but the file says it is refused")
                    assertEquals(expected.at("events"), Vectors.json(result.events), "$name, house $house: the events")
                    assertEquals(expected.at("state"), Vectors.json(result.state), "$name, house $house: the state after")
                    assertEquals(expected.text("fingerprint"), result.state.fingerprint, "$name, house $house: the fingerprint after")
                    assertEquals(GameState.TOTAL_SEEDS, result.state.totalSeeds, "$name, house $house: 48 seeds")
                } else {
                    val error = (played.exceptionOrNull() as? MoveException)?.error ?: throw played.exceptionOrNull()!!
                    val expected = refused[house.toString()] ?: fail("$name, house $house: refused (${error.rawValue}), but the file says it is played")
                    assertEquals(expected.jsonPrimitive.content, error.rawValue, "$name, house $house: why it is refused")
                }
            }
        }
    }

    // endregion
    // region games.json

    @Test
    fun `every game replays to the same fingerprints`() {
        val games = Vectors.read("games.json").list("games")
        assertEquals(132, games.size)
        val endings = mutableSetOf<String>()
        for (game in games) {
            val name = game.text("name")
            var state = GameState.initial(rules = Vectors.rules(game.at("rules")), sideToMove = Vectors.player(game.text("starter")))
            val houses = game.numbers("houses")
            val fingerprints = game.list("fingerprints").map { it.jsonPrimitive.content }
            assertEquals(houses.size, fingerprints.size, name)
            houses.forEachIndexed { ply, house ->
                state = state.playing(house).getOrElse { fail("$name: move $ply, house $house, is refused: $it") }.state
                if (state.fingerprint != fingerprints[ply]) {
                    fail("$name: after move $ply (house $house) the fingerprint is ${state.fingerprint}, the file says ${fingerprints[ply]}\n$state")
                }
            }
            assertEquals(game.at("final"), Vectors.json(state), "$name: the final position")
            assertTrue(state.isOver, "$name: the game is played to its end")
            assertTrue(state.legalMoves().isEmpty(), "$name: nothing is legal once it is over")
            endings += state.outcome!!.reason.rawValue
        }
        assertTrue(endings.containsAll(listOf("reachedWinningSeeds", "repetition", "territory", "roundLimit")), "the games end in the usual ways: $endings")
    }

    // endregion
    // region matches.json

    private fun match(json: JsonElement): OwareMatch = OwareMatch.decode(json.toString())

    private fun refusal(failure: OwareMatch.Failure) = buildJsonObject {
        when (failure) {
            is OwareMatch.Failure.NewerFormat -> { put("refused", "newerFormat"); put("version", failure.version) }
            is OwareMatch.Failure.IllegalMove -> { put("refused", "illegalMove"); put("ply", failure.ply); put("house", failure.house) }
            OwareMatch.Failure.TooLarge -> put("refused", "tooLarge")
            OwareMatch.Failure.GameIsOver -> put("refused", "gameIsOver")
            OwareMatch.Failure.NotYourTurn -> put("refused", "notYourTurn")
            is OwareMatch.Failure.NotThisTurn -> { put("refused", "notThisTurn"); put("expected", failure.expected); put("got", failure.got) }
            OwareMatch.Failure.GameNotOver -> put("refused", "gameNotOver")
            is OwareMatch.Failure.Unreadable -> put("refused", "unreadable: ${failure.why}")
        }
    }

    private fun <T> refusedOr(body: () -> T): Pair<T?, OwareMatch.Failure?> =
        try {
            body() to null
        } catch (refused: OwareMatch.Refused) {
            null to refused.failure
        }

    @Test
    fun `a match is read or refused as the file says`() {
        val entries = Vectors.read("matches.json").list("reading")
        assertEquals(9, entries.size)
        for (entry in entries) {
            val name = entry.text("name")
            val expect = entry.at("expect")
            val (match, failure) = refusedOr { match(entry.at("match")) }
            if (failure != null) {
                assertEquals(expect, refusal(failure), name)
                continue
            }
            val state = match!!.state()
            assertEquals(expect.text("starter"), if (match.starter == Player.South) "south" else "north", "$name: who starts")
            assertEquals(expect.number("game"), match.game, "$name: which game")
            assertEquals(expect.at("state"), Vectors.json(state), "$name: the position")
            assertEquals(expect.text("fingerprint"), state.fingerprint, "$name: the fingerprint")
            // What this app sends is what the file holds (keys in any order).
            if (entry.at("match").number("version") == OwareMatch.FORMAT_VERSION) {
                assertEquals(entry.at("match"), Json.parseToJsonElement(match.encoded()), "$name: written back the same")
            }
        }
    }

    private fun intent(json: JsonElement): OwareIntent = when (json.text("type")) {
        "play" -> OwareIntent.Play(json.number("house"), if (json.isNull("ply")) null else json.number("ply"))
        "resign" -> OwareIntent.Resign
        "rematch" -> OwareIntent.Rematch
        else -> error("not a request: $json")
    }

    @Test
    fun `a request changes the match or is refused as the file says`() {
        val entries = Vectors.read("matches.json").list("requests")
        assertEquals(14, entries.size)
        val refusals = mutableSetOf<String>()
        for (entry in entries) {
            val name = entry.text("name")
            val expect = entry.at("expect")
            val before = match(entry.at("match"))
            val (next, failure) = refusedOr { before.applying(intent(entry.at("intent")), from = Vectors.player(entry.text("from"))) }
            if (failure != null) {
                assertEquals(expect, refusal(failure), name)
                refusals += expect.text("refused")
                continue
            }
            assertEquals(expect.number("game"), next!!.game, "$name: which game")
            assertEquals(expect.number("starter"), next.starter.rawValue, "$name: who starts")
            assertEquals(expect.numbers("houses"), next.houses, "$name: the houses played")
            assertEquals(expect.flag("sameMatchID"), next.matchID == before.matchID, "$name: the match ID")
            val resigned: JsonElement = next.resignedBy?.let { JsonPrimitive(it.rawValue) } ?: JsonNull
            assertEquals(expect.jsonObject["resignedBy"] ?: JsonNull, resigned, "$name: who resigned")
        }
        assertEquals(setOf("notYourTurn", "notThisTurn", "illegalMove", "gameIsOver", "gameNotOver"), refusals)
    }

    @Test
    fun `one copy of a match replaces another as the file says`() {
        val entries = Vectors.read("matches.json").list("replacing")
        assertEquals(10, entries.size)
        for (entry in entries) {
            val candidate = match(entry.at("candidate"))
            val current = match(entry.at("current"))
            assertEquals(entry.flag("supersedes"), candidate.supersedes(current), entry.text("name"))
        }
    }

    // endregion
}
