package com.richardforjoe.oware

import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.HeritageContent
import com.richardforjoe.oware.game.HeritageContent.Block
import com.richardforjoe.oware.game.Journey
import com.richardforjoe.oware.game.Tutorial
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The words the player reads are written once, in the iOS app, and copied here. These tests read
 * the Swift files and fail when a name, a greeting, a lesson or a line of the game's story is
 * not the same in both, word for word and in the same order. To change a text, change the Swift
 * file first, then copy it.
 */
class WordsMatchIosTest {
    /** A Swift string in quotes, with `\"` inside it allowed. */
    private val quoted = """"((?:[^"\\]|\\.)*)""""

    private fun unescaped(literal: String): String = literal.replace("\\\"", "\"").replace("\\\\", "\\")

    private fun literals(swift: String): List<String> = Regex(quoted).findAll(swift).map { unescaped(it.groupValues[1]) }.toList()

    private fun numbers(text: String): List<Int> = text.split(",").map { it.trim().toInt() }

    @Test
    fun `Journey places, people and greetings are the iOS ones`() {
        val swift = TestSupport.ios("Oware/Sources/Game/Journey.swift").readText()
            .substringAfter("static let chapters").substringBefore("static func chapter")

        val ours = Journey.chapters.flatMap { chapter ->
            listOf(chapter.id, chapter.title, chapter.region, chapter.blurb) +
                chapter.opponents.flatMap { listOf(it.id, it.name, it.role, it.greeting) }
        }
        assertEquals(literals(swift), ours)

        val levels = Regex("""difficulty: \.(\w+), personality: \.(\w+)""").findAll(swift).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertEquals(24, levels.size)
        assertEquals(
            levels,
            Journey.chapters.flatMap { it.opponents }.map { it.difficulty.name.lowercase() to it.personality.name.lowercase() },
        )
    }

    @Test
    fun `lesson words, moves and positions are the iOS ones`() {
        val swift = TestSupport.ios("Oware/Sources/Game/Tutorial.swift").readText().substringAfter("static let namNamSteps")
        val swiftNamNam = swift.substringBefore("static let steps")
        val swiftAbapa = swift.substringAfter("static let steps")

        for ((source, steps) in listOf(swiftNamNam to Tutorial.namNamSteps, swiftAbapa to Tutorial.steps)) {
            val ours = steps.flatMap { listOfNotNull(it.title, it.prompt, it.requiredMove?.notation, it.afterText) }
            assertEquals(literals(source), ours)

            // nn([…], […]) and pos([…], […]), with stores when they are given.
            val positions = Regex("""(?:nn|pos)\(\[([\d, ]+)], \[([\d, ]+)](?:, stores: \[([\d, ]+)])?\)""").findAll(source).toList()
            val shown = steps.mapNotNull { it.position }
            assertEquals(positions.size, shown.size)
            for ((match, state) in positions.zip(shown)) {
                assertEquals(numbers(match.groupValues[1]) + numbers(match.groupValues[2]), state.houses)
                if (match.groupValues[3].isNotEmpty()) assertEquals(numbers(match.groupValues[3]), state.stores)
            }
        }
        // What the game screen says in a lesson (GameSession.swift on iOS).
        val session = TestSupport.ios("Oware/Sources/Game/GameSession.swift").readText()
        for (words in listOf("Tap Next to carry on", "Tap Play to start a game", "Tap the glowing house, ", "Ayekoo — well done", "Not that one. Try again.")) {
            assertTrue(words in session, words)
        }
    }

    @Test
    fun `rules and heritage are the iOS ones, block by block`() {
        val swift = TestSupport.ios("Oware/Sources/Screens/HeritageView.swift").readText()
        val calls = Regex("""\b(heading|sub|para|note)\($quoted\)""").findAll(swift)
            .map { it.groupValues[1] to unescaped(it.groupValues[2]) }.toList()

        // Swift writes each set of rules once, with both openings (shown first, shown second) at its top.
        val ours = HeritageContent.namNamRules(first = true).take(2) + HeritageContent.namNamRules(first = false) +
            HeritageContent.abapaRules(first = true).take(2) + HeritageContent.abapaRules(first = false) +
            HeritageContent.heritage.filterNot { it is Block.Picture }
        assertEquals(calls, ours.map { kind(it) to it.text })
        assertEquals(43, calls.size)

        val picture = HeritageContent.heritage.filterIsInstance<Block.Picture>().single()
        assertTrue("Image(\"${picture.name}\")" in swift)
        assertTrue(".accessibilityLabel(\"${picture.text}\")" in swift)
        assertEquals(1, HeritageContent.heritage.indexOf(picture), "the board's picture sits under the title")

        assertTrue("case rules = \"Rules\", heritage = \"Heritage\"" in swift)
        assertEquals(listOf("Rules", "Heritage"), HeritageContent.Tab.entries.map { it.rawValue })
    }

    private fun kind(block: Block): String = when (block) {
        is Block.Heading -> "heading"
        is Block.Sub -> "sub"
        is Block.Para -> "para"
        is Block.Note -> "note"
        is Block.Picture -> "picture"
    }

    @Test
    fun `the rules chosen in Settings come first, in full, and the other set follows`() {
        val namNamFirst = HeritageContent.rules(RuleSet.Variant.NamNam)
        assertEquals(Block.Heading("How to play"), namNamFirst[0])
        assertEquals(Block.Note("Nam-Nam, the rules this app is set to. Change them in Settings."), namNamFirst[1])
        assertEquals(listOf("How to play", "Abapa"), namNamFirst.filterIsInstance<Block.Heading>().map { it.text })

        val abapaFirst = HeritageContent.rules(RuleSet.Variant.Abapa)
        assertEquals(Block.Heading("How to play"), abapaFirst[0])
        assertEquals(Block.Note("Abapa, the rules this app is set to. Change them in Settings."), abapaFirst[1])
        assertEquals(listOf("How to play", "Nam-Nam"), abapaFirst.filterIsInstance<Block.Heading>().map { it.text })

        // Whichever comes first, nothing of either set is left out.
        assertEquals(HeritageContent.namNamRules(true).drop(2), HeritageContent.namNamRules(false).drop(1))
        assertEquals(HeritageContent.abapaRules(true).drop(2), HeritageContent.abapaRules(false).drop(2))
    }

    @Test
    fun `each Adinkra symbol keeps its meaning and its one use`() {
        // The meanings are the comments above each glyph in AdinkraIcons.swift.
        val comments = TestSupport.ios("Oware/Sources/Support/AdinkraIcons.swift").readLines()
            .map { it.trim() }.filter { it.startsWith("///") }.joinToString(" ") { it.removePrefix("///").trim() }
        val game = TestSupport.ios("Oware/Sources/Screens/GameView.swift").readText()

        assertEquals(listOf("Sankofa", "Nyansapo", "Adinkrahene"), HeritageContent.adinkra.map { it.name })
        for (symbol in HeritageContent.adinkra) {
            assertTrue(symbol.meaning.startsWith(symbol.name))
            assertTrue(symbol.meaning in comments, "${symbol.name}: ${symbol.meaning}")
            val use = symbol.usedFor
            if (use == null) {
                assertTrue("Adinkra.${symbol.name}()" !in game, "${symbol.name} is used on iOS now: say what for")
            } else {
                assertTrue("Used for $use." in comments, symbol.name)
                // The glyph is the picture on that button.
                val button = game.substringAfter("Adinkra.${symbol.name}()").substringBefore("Adinkra.")
                assertTrue(".accessibilityLabel(\"$use\")" in button, "${symbol.name} marks $use")
            }
        }
    }
}
