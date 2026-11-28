package com.richardforjoe.oware.engine

import com.richardforjoe.oware.ai.PuzzleSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * A damaged or hand-edited save must be refused with an error, never crash the app on load. The
 * twin of the Swift `CorruptSaveTests`, against what Android really reads.
 *
 * Swift saves a `GameState` as JSON, so its tests damage a state. Android never writes a state:
 * - a game is saved as an `OwareMatch` (the rules and the houses played) and replayed, so the
 *   position, stores, territory, round and move number cannot be damaged, only the moves;
 * - the one place a position and a move are read from JSON is a riddle file (`PuzzleSet`).
 *
 * So each Swift case is twinned against whichever of the two holds the same kind of thing, and
 * the Swift cases with nothing to hold them on Android are named where they would be.
 * "Refused" means [OwareMatch.Refused] or [PuzzleSet.Unreadable] and nothing else: those are what
 * the app catches.
 */
class CorruptSaveTest {
    /** A real mid-game save (Nam-Nam, round 2), as the JSON the app writes. */
    private fun savedMatch(): OwareMatch {
        var s = GameState.initial(rules = RuleSet.namNam)
        val rng = LCG(1uL)
        val played = mutableListOf<Int>()
        fun play(move: Move) {
            s = s.applying(move).state
            played += move.absoluteIndex
        }
        while (s.round == 1 && !s.isOver) play(rng.pick(s.legalMoves()) ?: break)
        s.legalMoves().firstOrNull()?.let(::play)
        return OwareMatch(rules = RuleSet.namNam, houses = played)
    }

    private fun savedJSON(): JsonObject = Json.parseToJsonElement(savedMatch().encoded()).jsonObject

    /** A riddle file with one riddle, as the Swift tool writes it, with parts swapped for damaged ones. */
    private fun riddle(
        houses: String = "[4,4,4,4,4,4,4,4,4,4,4,4]",
        stores: String = "[0,0]",
        solution: String = """{"absoluteIndex":7,"player":1}""",
    ) = """{"puzzles":[{"difficulty":1,"houses":$houses,"id":"x","kind":"captureInOne","solution":$solution,"stores":$stores,"target":2,"toMove":1}]}"""

    private fun assertMatchRefused(text: String, what: String) {
        assertFailsWith<OwareMatch.Refused>(what) { OwareMatch.decode(text) }
    }

    /**
     * Swift: `badMoves`, the same five moves. A riddle's answer is the one move Android reads from
     * JSON; in a saved game a move is a house number, checked below as well.
     */
    @Test
    fun `moves off the board are refused`() {
        for (move in listOf(
            """{"player":0,"absoluteIndex":12}""", """{"player":1,"absoluteIndex":-1}""",
            """{"player":0,"house":6}""", """{"player":1,"house":-3}""", """{"player":2,"absoluteIndex":3}""",
        )) {
            assertFailsWith<PuzzleSet.Unreadable>(move) { PuzzleSet.decode(riddle(solution = move)) }
        }
        val saved = savedJSON()
        val played = (saved.getValue("houses") as JsonArray).toList()
        for (house in listOf(12, -1, 40, -3)) {
            val damaged = JsonObject(saved + ("houses" to JsonArray(played + JsonPrimitive(house))))
            val failure = refused { OwareMatch.decode(damaged.toString()) }
            assertEquals(OwareMatch.Failure.IllegalMove(ply = played.size, house = house), failure)
        }
    }

    /** Swift: `goodMoves`. */
    @Test
    fun `good moves, old and new format, still load`() {
        assertEquals(Move(Player.North, 11), PuzzleSet.decode(riddle(solution = """{"player":1,"absoluteIndex":11}""")).puzzles[0].solution)
        assertEquals(move("B3"), PuzzleSet.decode(riddle(solution = """{"player":1,"house":2}""")).puzzles[0].solution)
    }

    /**
     * Swift: `damagedStates`. Its cases, and where each is on Android:
     * - "houses: 11", "houses: negative", "houses: huge", "stores: 3", "stores: negative": a riddle's position.
     * - "lastMove: off board": a riddle's answer (above) and a saved game's moves (above and here).
     * - "territory: 5", "moveNumber: negative", "round: 0": nothing on Android reads these; they
     *   are worked out by replaying the moves, so they cannot be damaged.
     * The rest here is damage a saved match can have that a Swift state cannot.
     */
    @Test
    fun `damaged positions are refused`() {
        val positions = mapOf(
            "houses: 11" to riddle(houses = "[4,4,4,4,4,4,4,4,4,4,4]"),
            "houses: negative" to riddle(houses = "[-4,4,4,4,4,4,4,4,4,4,4,4]"),
            "houses: huge" to riddle(houses = "[9223372036854775807,4,4,4,4,4,4,4,4,4,4,4]"),
            "houses: more than there are seeds" to riddle(houses = "[2147483647,4,4,4,4,4,4,4,4,4,4,4]"),
            "houses: 49 in one" to riddle(houses = "[49,0,0,0,0,0,0,0,0,0,0,0]"),
            "houses: not numbers" to riddle(houses = """["4",4,4,4,4,4,4,4,4,4,4,4]"""),
            "stores: 3" to riddle(stores = "[0,0,0]"),
            "stores: negative" to riddle(stores = "[-1,1]"),
            "stores: more than there are seeds" to riddle(stores = "[49,0]"),
        )
        for ((damage, text) in positions) assertFailsWith<PuzzleSet.Unreadable>(damage) { PuzzleSet.decode(text) }

        val saved = savedJSON()
        fun with(key: String, value: String): String = JsonObject(saved + (key to Json.parseToJsonElement(value))).toString()
        fun withRule(key: String, value: String): String {
            val rules = JsonObject(saved.getValue("rules").jsonObject + (key to Json.parseToJsonElement(value)))
            return JsonObject(saved + ("rules" to rules)).toString()
        }
        fun without(key: String): String = JsonObject(saved - key).toString()
        val matches = mapOf(
            "houses: not a list" to with("houses", "3"),
            "houses: text" to with("houses", """["2"]"""),
            "houses: a fraction" to with("houses", "[2.5]"),
            "houses: huge" to with("houses", "[9223372036854775807]"),
            "houses: a list inside" to with("houses", "[[2]]"),
            "houses: an illegal first move" to with("houses", "[6]"),
            "houses: a house that is not the mover's, later on" to with("houses", "[0,0]"),
            "houses: missing" to without("houses"),
            "starter: 2" to with("starter", "2"),
            "starter: text" to with("starter", "\"south\""),
            "resignedBy: 7" to with("resignedBy", "7"),
            "game: text" to with("game", "\"x\""),
            "matchID: not an id" to with("matchID", "\"x\""),
            "matchID: a number" to with("matchID", "7"),
            "version: missing" to without("version"),
            "version: text" to with("version", "\"2\""),
            "version: newer" to with("version", "3"),
            "rules: missing" to without("rules"),
            "rules: a list" to with("rules", "[]"),
            "rules: unknown game" to withRule("variant", "\"chess\""),
            "rules: unknown grand slam" to withRule("grandSlam", "\"sometimes\""),
            "rules: mustFeed as a number" to withRule("mustFeed", "1"),
            "rules: winningSeeds as text" to withRule("winningSeeds", "\"25\""),
            "rules: repetitionLimit huge" to withRule("repetitionLimit", "9223372036854775807"),
            "rules: maxRounds as a list" to withRule("maxRounds", "[20]"),
        )
        for ((damage, text) in matches) assertMatchRefused(text, damage)
        // The save itself is good: it is the damage that is refused.
        assertEquals(savedMatch().houses, OwareMatch.decode(saved.toString()).houses)
    }

    /**
     * Swift: `oldLastCapturerKey`: a save with a key that is no longer used still loads. A match
     * has never had that key; the same promise for it is that a key this app does not know
     * (one a later version adds, say) does not stop the game loading.
     */
    @Test
    fun `a save with a key this app does not know still loads`() {
        val saved = savedJSON()
        val match = OwareMatch.decode(JsonObject(saved + ("lastCapturer" to JsonPrimitive(1))).toString())
        assertEquals(48, match.state().totalSeeds)
        assertEquals(savedMatch().state(), match.state())
    }

    /**
     * Swift: `fuzzedSaves`. Random damage to a real save: reading it is either refused or gives a
     * match that can be played (including by asking it for moves that are not legal) without
     * anything but a refusal. The damage is to the match's own keys and to its rules.
     */
    @Test
    fun `randomly damaged saves are refused or play on, and never crash`() {
        val rng = LCG(99uL)
        val original = savedJSON()
        val keys = (original.keys + "resignedBy").sorted()
        val ruleKeys = original.getValue("rules").jsonObject.keys.sorted()
        val values: List<JsonElement> = listOf("-1", "0", "1", "5", "12", "48", "49", "1000000", "\"x\"", "null", "[]", "[4,4]",
            "[1,1,1,1,1,1,1,1,1,1,1,1]", "[0,0,0,0,0,0,0,0,0,0,0,0]", "[0,1]", "true", "{}").map(Json::parseToJsonElement)
        fun pick(count: Int) = (rng.next() % count.toULong()).toInt()
        var loaded = 0
        var refusedCount = 0
        repeat(400) {
            val json = original.toMutableMap()
            repeat(1 + pick(3)) {
                val value = if (pick(4) == 0) null else values[pick(values.size)]
                if (pick(3) == 0) {
                    // Damage inside the rules.
                    val rules = (json["rules"] as? JsonObject ?: JsonObject(emptyMap())).toMutableMap()
                    val key = ruleKeys[pick(ruleKeys.size)]
                    if (value == null) rules.remove(key) else rules[key] = value
                    json["rules"] = JsonObject(rules)
                } else {
                    val key = keys[pick(keys.size)]
                    if (value == null) json.remove(key) else json[key] = value
                }
            }
            val text = JsonObject(json).toString()
            var match = try {
                OwareMatch.decode(text)
            } catch (_: OwareMatch.Refused) {
                refusedCount += 1
                return@repeat
            } catch (other: Exception) {
                fail("a damaged save must be refused, not fail with $other\n$text")
            }
            loaded += 1
            var state = match.state()
            assertTrue(state.toString().isNotEmpty() && state.positionKey.isNotEmpty())
            assertEquals(16, state.fingerprint.length)
            repeat(20) {
                val house = pick(12)
                val player = if (pick(2) == 0) Player.South else Player.North
                try {
                    state = state.applying(Move(player, house)).state
                } catch (_: MoveException) {
                    // Refused by the rules: what should happen to most of these.
                }
                try {
                    match = match.playing(pick(14) - 1)
                } catch (_: OwareMatch.Refused) {
                    // And by the match.
                }
                state.legalMoves().firstOrNull()?.let { state = state.applying(it).state }
            }
            assertEquals(48, state.totalSeeds, text)
            assertEquals(48, OwareMatch.decode(match.encoded()).state().totalSeeds, text)
        }
        assertTrue(loaded > 0 && refusedCount > 0, "loaded $loaded, refused $refusedCount")
    }

    /** Swift: `garbage`. */
    @Test
    fun `garbage is refused`() {
        for (text in listOf("", "{}", "[]", "null", "{\"houses\": 3}", "not json", "{\"houses\":", "\u0000", "7", "\"match\"")) {
            assertMatchRefused(text, "match: $text")
            assertFailsWith<PuzzleSet.Unreadable>("riddles: $text") { PuzzleSet.decode(text) }
        }
        // A real save cut off part-way, at every length.
        val whole = savedMatch().encoded()
        for (length in 0 until whole.length step 7) assertMatchRefused(whole.substring(0, length), "cut at $length")
        // JsonNull where an object should be.
        assertMatchRefused(JsonObject(mapOf("version" to JsonPrimitive(2), "rules" to JsonNull, "houses" to JsonArray(emptyList()))).toString(), "null rules")
    }
}
