package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.oware.ai.AIPlayer
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import kotlin.math.max

/**
 * The Journey: eight places in Ghana, each with three opponents. Opponents are respectful
 * archetypes with Akan, Ewe, Ga and Dagbani names appropriate to each region. Rewards are
 * cosmetic only; the rules never change.
 *
 * The twin of `Journey.swift`. Every name and word here is copied from it; `WordsMatchIosTest`
 * fails if the two drift apart.
 */
object Journey {
    data class Opponent(
        val id: String,
        val name: String,
        val role: String,
        val greeting: String,
        val difficulty: Difficulty,
        val personality: Personality,
    ) {
        /** The computer player for this opponent (on iOS, `GameMode.aiPlayer`). */
        val aiPlayer: AIPlayer get() = AIPlayer(difficulty, personality)

        /** The name of a game against this opponent (on iOS, `GameMode.title`). */
        val title: String get() = "$name · $role"
    }

    data class Chapter(
        val id: String,
        val title: String,
        val region: String,
        val blurb: String,
        val opponents: List<Opponent>,
    )

    val chapters: List<Chapter> = listOf(
        Chapter(
            id = "kumasi", title = "Kumasi", region = "Ashanti Region",
            blurb = "The Garden City. In the shade near Manhyia, boards come out in the late afternoon.",
            opponents = listOf(
                Opponent("kumasi-1", "Kofi", "drummer's apprentice", "Akwaaba. Go easy on me — I only learned last week.", Difficulty.Beginner, Personality.balanced),
                Opponent("kumasi-2", "Akua", "student", "I count faster than you. Let's see.", Difficulty.Beginner, Personality.trickster),
                Opponent("kumasi-3", "Yaw", "taxi driver", "Every day I play at the station. Sit.", Difficulty.Learner, Personality.aggressive),
            ),
        ),
        Chapter(
            id = "bonwire", title = "Bonwire", region = "Kente village",
            blurb = "Looms clack all day. Between strips of cloth, the weavers play for tea.",
            opponents = listOf(
                Opponent("bonwire-1", "Abena", "weaver", "Patience makes the cloth. Patience makes the game.", Difficulty.Learner, Personality.cautious),
                Opponent("bonwire-2", "Kwabena", "master weaver", "Adweneasa — my skill is exhausted. Yours?", Difficulty.Learner, Personality.hoarder),
                Opponent("bonwire-3", "Nana Afua", "elder", "Sit down, child. Watch my hands, not the seeds.", Difficulty.Player, Personality.balanced),
            ),
        ),
        Chapter(
            id = "bosomtwe", title = "Lake Bosomtwe", region = "Ashanti Region",
            blurb = "A crater lake ringed by hills. Fishermen play on planks by the water.",
            opponents = listOf(
                Opponent("bosomtwe-1", "Kwesi", "fisherman", "The lake is calm. I am not.", Difficulty.Player, Personality.aggressive),
                Opponent("bosomtwe-2", "Adwoa", "guesthouse keeper", "Everyone who stays here loses to me once.", Difficulty.Player, Personality.trickster),
                Opponent("bosomtwe-3", "Kojo", "teacher", "I teach arithmetic with this board. Shall we?", Difficulty.Player, Personality.cautious),
            ),
        ),
        Chapter(
            id = "techiman", title = "Techiman", region = "Bono Region",
            blurb = "Bono country, where the game is as old as the market. Traders play between sales.",
            opponents = listOf(
                Opponent("techiman-1", "Ama", "yam trader", "Buy something first. Then we play.", Difficulty.Player, Personality.hoarder),
                Opponent("techiman-2", "Kwaku", "goldsmith", "Small, careful moves. Like my work.", Difficulty.Strong, Personality.cautious),
                Opponent("techiman-3", "Nana Yaa", "queen mother", "They say Opoku Ware settled quarrels with this game. Let us have no quarrel.", Difficulty.Strong, Personality.balanced),
            ),
        ),
        Chapter(
            id = "capecoast", title = "Cape Coast", region = "Central Region",
            blurb = "Salt air and old stone. On the beach the seeds are cowries and the sun is low.",
            opponents = listOf(
                Opponent("capecoast-1", "Esi", "fish smoker", "The tide waits. I don't.", Difficulty.Strong, Personality.aggressive),
                Opponent("capecoast-2", "Ekow", "boat builder", "A good hull, a good board — both need balance.", Difficulty.Strong, Personality.balanced),
                Opponent("capecoast-3", "Uncle Kobina", "retired headmaster", "I have failed better players than you. Begin.", Difficulty.Strong, Personality.trickster),
            ),
        ),
        Chapter(
            id = "accra", title = "Makola, Accra", region = "Greater Accra",
            blurb = "The market never stops. The Ga call the game awele; the rules are the same.",
            opponents = listOf(
                Opponent("accra-1", "Naa Dede", "cloth seller", "Ayekoo if you win. Nobody has yet.", Difficulty.Strong, Personality.trickster),
                Opponent("accra-2", "Nii Lartey", "mechanic", "I fix engines all day. Your plan too.", Difficulty.Master, Personality.aggressive),
                Opponent("accra-3", "Auntie Adjoa", "chop bar owner", "Eat first. Then lose.", Difficulty.Master, Personality.hoarder),
            ),
        ),
        Chapter(
            id = "volta", title = "Ho", region = "Volta Region",
            blurb = "Ewe country under the hills. Here the game is adji, and it is played hard.",
            opponents = listOf(
                Opponent("volta-1", "Selorm", "farmer", "Rain makes the yam. Patience makes the win.", Difficulty.Master, Personality.cautious),
                Opponent("volta-2", "Dzifa", "nurse", "I see everything. Including your next move.", Difficulty.Master, Personality.balanced),
                Opponent("volta-3", "Togbe Edem", "chief", "In my court we settle things with seeds.", Difficulty.Master, Personality.trickster),
            ),
        ),
        Chapter(
            id = "tamale", title = "Tamale", region = "Northern Region",
            blurb = "Dust and bright light. In Dagbani the game is wali; the savannah players are famous.",
            opponents = listOf(
                Opponent("tamale-1", "Amina", "shea butter maker", "My hands are strong. So is my game.", Difficulty.Master, Personality.aggressive),
                Opponent("tamale-2", "Fuseini", "cattle trader", "I count cattle all day. Seeds are easy.", Difficulty.Grandmaster, Personality.hoarder),
                Opponent("tamale-3", "Alhassan", "the champion", "You came a long way. Show me why.", Difficulty.Grandmaster, Personality.balanced),
            ),
        ),
    )

    fun chapter(index: Int): Chapter? = chapters.getOrNull(index)

    fun opponent(chapter: Int, index: Int): Opponent? = chapter(chapter)?.opponents?.getOrNull(index)

    /** Stars for a finished match from the human's (south) point of view. */
    fun stars(state: GameState): Int {
        if (state.outcome?.winner != Player.South) return 0
        if (state.rules.variant == RuleSet.Variant.NamNam) {
            // Nam-Nam is won by taking all twelve houses; the fewer rounds it takes, the more stars.
            val rounds = max(state.roundHistory.size, 1)
            if (rounds <= 3) return 3
            if (rounds <= 5) return 2
            return 1
        }
        val seeds = state.store(Player.South)
        if (seeds >= 32) return 3
        if (seeds >= 28) return 2
        return 1
    }
}

/** Stars earned per opponent, kept in a [ProgressStore] (UserDefaults on iOS). */
class JourneyProgress(private val store: ProgressStore) {
    var stars: Map<String, Int> by mutableStateOf(store.journeyStars)
        private set

    fun stars(opponent: Journey.Opponent): Int = stars[opponent.id] ?: 0
    fun stars(chapter: Journey.Chapter): Int = chapter.opponents.sumOf { stars(it) }
    val totalStars: Int get() = stars.values.sum()

    /** Every chapter is free. A chapter opens once every opponent in the previous chapter has been beaten. */
    fun isReached(chapterIndex: Int): Boolean {
        if (chapterIndex <= 0) return true
        val previous = Journey.chapter(chapterIndex - 1) ?: return true
        return previous.opponents.all { stars(it) > 0 }
    }

    /** Every opponent in the chapter has been beaten. */
    fun isComplete(chapterIndex: Int): Boolean {
        val chapter = Journey.chapter(chapterIndex) ?: return false
        return chapter.opponents.all { stars(it) > 0 }
    }

    /** Every chapter is free; play is the only gate. */
    fun isUnlocked(chapterIndex: Int): Boolean = isReached(chapterIndex)

    /** Keeps the best result: fewer stars than before change nothing. */
    fun record(newStars: Int, opponent: Journey.Opponent) {
        if (newStars <= stars(opponent)) return
        stars = stars + (opponent.id to newStars)
        store.journeyStars = stars
    }

    fun reset() {
        stars = emptyMap()
        store.clearJourney()
    }

    /** What a finished Journey game changed: the new star total, and the chapter it completed, if any. */
    data class Recorded(val totalStars: Int, val chapterCompleted: Int?)

    /**
     * Records a finished game against `Journey.opponent(chapter, opponent)`.
     *
     * A seam: on iOS this is the Journey part of `GameSession.recordResult`, which then hands
     * the result to analytics and Game Center (`PlayerEvents.journeyProgress`). The Android
     * `GameSession` has no Journey mode yet; when it does, it calls this once per finished game
     * and passes what comes back on. Null when there is no such opponent.
     */
    fun recordResult(state: GameState, chapter: Int, opponent: Int): Recorded? {
        val played = Journey.opponent(chapter, opponent) ?: return null
        val wasComplete = isComplete(chapter)
        record(Journey.stars(state), played)
        val completed = !wasComplete && isComplete(chapter)
        return Recorded(totalStars, if (completed) chapter else null)
    }
}
