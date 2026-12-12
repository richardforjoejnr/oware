package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.Envelope
import com.richardforjoe.matchkit.RoomMessage
import com.richardforjoe.matchkit.encoded
import com.richardforjoe.oware.game.online.OwareTable
import com.richardforjoe.oware.game.online.OwareTableCoder
import com.richardforjoe.oware.game.online.TableIntent
import com.richardforjoe.oware.game.online.TableIntentCoder
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json

/**
 * What two phones playing Oware send each other, as it is on the wire: every example in
 * `shared/vectors/room-v2` is read with the kit's room types and the app's own `OwareTable`,
 * and written back the same. The iOS app does the same with the same files
 * (`ios/apps/lelu-oware/OwareTests/RoomVectorTests.swift`), so a test failing here means the two apps
 * could not play each other: fix the Kotlin, never the example.
 */
class RoomVectorTest {
    private val files = Vectors.files("room-v2")

    private fun envelope(example: Vectors.Example): Envelope<RoomMessage<OwareTable, TableIntent>> =
        RoomMessage.envelope(example.data, OwareTableCoder, TableIntentCoder)

    private fun message(name: String): RoomMessage<OwareTable, TableIntent> =
        envelope(files.firstOrNull { it.name == "$name.json" } ?: fail("no example $name")).body

    private fun table(name: String): OwareTable =
        (message(name) as? RoomMessage.Snapshot ?: fail("$name is not a snapshot")).snapshot

    @Test
    fun `every example is read and written back the same`() {
        assertEquals(22, files.size, "an example was added or removed")
        assertTrue(files.any { it.name == "player.json" }, "a phone's player number, told once seated")
        for (file in files) {
            val written = envelope(file).encoded(OwareTableCoder, TableIntentCoder)
            Vectors.assertSameJson(file.json, Json.parseToJsonElement(String(written, Charsets.UTF_8)), file.name)
        }
    }

    @Test
    fun `intents say what the examples say`() {
        fun intent(name: String): TableIntent =
            (message("oware/$name") as? RoomMessage.Intent ?: fail("$name is not an intent")).intent
        assertEquals(TableIntent.Pace(0.6), intent("intent-pace"))
        assertEquals(TableIntent.Ready(stateHash = "2de35c20d63699b4"), intent("intent-ready"))
        assertEquals(TableIntent.Game(OwareIntent.Play(house = 9)), intent("intent-play"))
        assertEquals(TableIntent.Game(OwareIntent.Play(house = 9, ply = 1)), intent("intent-play-ply"))
        assertEquals(TableIntent.Game(OwareIntent.Resign), intent("intent-resign"))
        assertEquals(TableIntent.Game(OwareIntent.Rematch), intent("intent-rematch"))
        assertEquals(TableIntent.DeclineRematch, intent("intent-decline-rematch"))
    }

    @Test
    fun `snapshots say what the examples say`() {
        val id = UUID.fromString("6F1E2D3C-4B5A-4978-8A69-5B4C3D2E1F00")
        val opening = OwareTable.opening(OwareMatch(rules = RuleSet.abapa, matchID = id), paces = mapOf(Player.South to 0.35))
        assertEquals(opening, table("oware/snapshot-opening"))

        val playing = opening.copy(
            match = opening.match.copy(houses = listOf(2, 9)),
            paces = opening.paces + (Player.North to 0.6),
            ready = setOf(Player.South, Player.North),
            stateHash = "1a94966d4dd55eca",
        )
        assertEquals(playing, table("oware/snapshot-playing"))

        val resigned = playing.copy(
            match = playing.match.copy(resignedBy = Player.North),
            rematchAsked = setOf(Player.South),
            stateHash = "63e16950d99c7d58",
        )
        assertEquals(resigned, table("oware/snapshot-resigned"))

        // North said not now to South's request: nobody is asking, and it says who answered.
        val declined = resigned.copy(rematchAsked = emptySet(), rematchDeclinedBy = Player.North, rematchRound = 1)
        assertEquals(declined, table("oware/snapshot-rematch-declined"))

        // South asked again and nobody answered for a minute.
        val lapsed = resigned.copy(rematchAsked = emptySet(), rematchLapsedFor = Player.South, rematchRound = 2)
        assertEquals(lapsed, table("oware/snapshot-rematch-lapsed"))

        val outOfStep = OwareTable(
            OwareMatch(rules = RuleSet.namNam, starter = Player.North, matchID = id, game = 2), isOutOfStep = true,
        )
        assertEquals(outOfStep, table("oware/snapshot-out-of-step"))

        val welcome = message("oware/welcome") as? RoomMessage.Welcome ?: fail("welcome")
        assertEquals(1, welcome.seat)
        assertEquals(mapOf(0 to "Ama", 1 to "Kofi"), welcome.names)
        assertEquals(opening, welcome.snapshot)
    }

    /**
     * The fingerprints in the examples are the Swift engine's own, so the Kotlin engine, replaying
     * the same moves, must arrive at the same text: it is how two phones check they hold one game.
     */
    @Test
    fun `the fingerprints in the examples are the engine's own`() {
        for (name in listOf("snapshot-opening", "snapshot-playing", "snapshot-resigned", "snapshot-rematch-declined", "snapshot-rematch-lapsed")) {
            val table = table("oware/$name")
            assertEquals(table.stateHash, table.match.state().fingerprint, name)
        }
    }
}
