package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet

/**
 * "Learn from Nana": a short guided lesson. Each step shows a position, a prompt, and
 * (optionally) the one move the learner must make before continuing.
 *
 * The twin of `Tutorial.swift`. Every word here is copied from it; `WordsMatchIosTest` fails if
 * the two drift apart.
 */
object Tutorial {
    data class Step(
        val title: String,
        val prompt: String,
        /** Position to show; null means the standard opening. */
        val position: GameState?,
        /** The move the learner must make; null for read-only steps. */
        val requiredMove: Move?,
        /** Shown after the required move is made. */
        val afterText: String?,
    )

    private fun pos(a: List<Int>, b: List<Int>, stores: List<Int> = listOf(0, 0), rules: RuleSet = RuleSet.abapa): GameState =
        GameState.of(houses = a + b, stores = stores, sideToMove = Player.South, rules = rules)

    private fun move(notation: String): Move = requireNotNull(Move.fromNotation(notation)) { "not a house: $notation" }

    /** The lesson for the rules chosen in Settings. */
    fun steps(variant: RuleSet.Variant): List<Step> = if (variant == RuleSet.Variant.NamNam) namNamSteps else steps

    /** Nam-Nam: sowing and roaming, fours on each side, feeding, the last four and territory. */
    val namNamSteps: List<Step> = run {
        // Seeds not on the board sit in the stores, so every lesson is a real 48-seed position.
        fun nn(a: List<Int>, b: List<Int>, stores: List<Int>? = null): GameState {
            val spare = 48 - (a + b).sum()
            return pos(a, b, stores = stores ?: listOf(spare - spare / 2, spare / 2), rules = RuleSet.namNam)
        }
        listOf(
            Step(
                title = "Akwaaba",
                prompt = "Welcome to Nam-Nam, \"to roam\". The board has twelve houses with four seeds in each. Yours are the six named A1 to A6 in gold on the board; the other player's are B1 to B6. The small number beside each house is how many seeds it holds.",
                position = null, requiredMove = null, afterText = null,
            ),
            Step(
                title = "Sowing",
                prompt = "You pick up all the seeds from one of your houses and drop one in each house after it, in order: A1 to A6, then B1 to B6, then round again. Tap the glowing house, A3. It has two seeds.",
                position = nn(listOf(0, 0, 2, 0, 0, 0), listOf(0, 0, 0, 1, 1, 1)), requiredMove = move("A3"),
                afterText = "The seeds went into A4 and A5. Your last seed fell into an empty house, so your turn ended.",
            ),
            Step(
                title = "Roaming",
                prompt = "If your last seed lands among other seeds, scoop them all up and keep sowing. Tap the glowing house, A3, and watch the seeds roam.",
                position = nn(listOf(0, 0, 2, 0, 2, 0), listOf(0, 0, 0, 1, 1, 1)), requiredMove = move("A3"),
                afterText = "A5 already held seeds, so you picked them up and carried on until a seed landed in an empty house.",
            ),
            Step(
                title = "Making four",
                prompt = "Any house on your side that reaches four seeds is yours, even in the middle of sowing. Tap the glowing house, A1. Its seeds pass A2, which holds three.",
                position = nn(listOf(2, 3, 0, 0, 0, 0), listOf(1, 1, 1, 1, 1, 2)), requiredMove = move("A1"),
                afterText = "A2 made four and went straight to your store.",
            ),
            Step(
                title = "Four on their side",
                prompt = "A house on the other side is yours only if your last seed makes it four. B1 holds three. Tap the glowing house, A6.",
                position = nn(listOf(0, 0, 0, 0, 0, 1), listOf(3, 1, 1, 1, 1, 2)), requiredMove = move("A6"),
                afterText = "Your last seed made four in B1, so you took it.",
            ),
            Step(
                title = "Careful",
                prompt = "If you make four on their side with a seed that is not your last, the four is theirs. Tap the glowing house, A6, and see.",
                position = nn(listOf(0, 0, 0, 0, 0, 2), listOf(3, 0, 1, 1, 1, 1)), requiredMove = move("A6"),
                afterText = "B1 reached four before your last seed, so it went to the other player.",
            ),
            Step(
                title = "Feeding",
                prompt = "If the other side has no seeds, you must give them some when you can. Only A6 reaches across. Tap the glowing house, A6.",
                position = nn(listOf(1, 0, 0, 0, 0, 1), listOf(0, 0, 0, 0, 0, 0), stores = listOf(23, 23)), requiredMove = move("A6"),
                afterText = "If nobody can be fed, the round ends and each keeps the seeds on their own side.",
            ),
            Step(
                title = "The last four",
                prompt = "When only eight seeds are left, whoever takes the next four also takes the last four, and the round ends. Tap the glowing house, A1.",
                position = nn(listOf(1, 3, 0, 0, 0, 0), listOf(0, 0, 0, 0, 4, 0), stores = listOf(20, 20)), requiredMove = move("A1"),
                afterText = "You finished the round with 28 seeds: seven houses' worth. Next round, one of their houses is yours.",
            ),
            Step(
                title = "Winning",
                prompt = "Each round, the seeds you win fill houses four at a time; win more than 24 and you take houses from the other side. Hold all twelve to win. Medaase — now play.",
                position = null, requiredMove = null, afterText = null,
            ),
        )
    }

    val steps: List<Step> = listOf(
        Step(
            title = "Akwaaba",
            prompt = "Welcome. The board has twelve houses with four seeds in each. Yours are the six named A1 to A6 in gold on the board; the other player's are B1 to B6. The small number beside each house is how many seeds it holds.",
            position = null, requiredMove = null, afterText = null,
        ),
        Step(
            title = "Sowing",
            prompt = "You pick up all the seeds from one of your houses and drop one in each house after it, in order: A1 to A6, then B1 to B6, then round again. Tap the glowing house, A3.",
            position = null, requiredMove = move("A3"),
            afterText = "Its four seeds went into A4, A5, A6 and B1. Seeds always travel in that order round the board.",
        ),
        Step(
            title = "Capturing",
            prompt = "If your last seed lands in one of their houses and makes it 2 or 3, you capture those seeds. A6 holds one seed and B1 holds two. Tap the glowing house, A6.",
            position = pos(listOf(4, 4, 4, 4, 4, 1), listOf(2, 4, 4, 4, 4, 4)), requiredMove = move("A6"),
            afterText = "B1 became 3 and the seeds went to your store. Only 2s and 3s are captured, and only when the last seed makes them.",
        ),
        Step(
            title = "Chains",
            prompt = "Captures walk backwards. A6 has four seeds: they will make B1, B2, B3 and B4 all 2s and 3s. Tap the glowing house, A6.",
            position = pos(listOf(4, 4, 5, 4, 1, 4), listOf(1, 2, 2, 1, 4, 4)), requiredMove = move("A6"),
            afterText = "Ten seeds in one move. The chain stops at the first house that is not a 2 or 3.",
        ),
        Step(
            title = "Not everything",
            prompt = "You may never take all the other side's seeds. Here A6 would capture everything, so the capture is forfeited. Tap the glowing house, A6, and watch.",
            position = pos(listOf(4, 4, 5, 4, 1, 3), listOf(1, 1, 2, 0, 0, 0)), requiredMove = move("A6"),
            afterText = "The seeds stayed. The other player must always be left something to play.",
        ),
        Step(
            title = "Feeding",
            prompt = "If the other side is empty, you must give them seeds when you can. Only A6 reaches across here. Tap the glowing house, A6.",
            position = pos(listOf(1, 0, 0, 0, 0, 1), listOf(0, 0, 0, 0, 0, 0), stores = listOf(22, 24)), requiredMove = move("A6"),
            afterText = "Oware is generous by rule. A player who cannot feed keeps their own seeds and the game ends.",
        ),
        Step(
            title = "Winning",
            prompt = "The first to 25 seeds wins; 24 each is a draw. Medaase — now play.",
            position = null, requiredMove = null, afterText = null,
        ),
    )

    // region What the game screen does with a step
    //
    // A seam. On iOS these live in `GameSession` (mode `.tutorial(step:)`: `startTutorial`,
    // `turnDescription`, `highlightedHouse`, `reasonHouseIsBlocked`). The Android `GameSession`
    // is Pass & Play only for now, so the lesson's own rules are kept here as plain functions for
    // the lesson screen to call. `stepDone` is iOS's `tutorialStepDone`: true once the step's
    // move has been played, and from the start on a step with nothing to play.

    /** The position a step opens on: its own, or the standard opening under the lesson's rules. */
    fun position(step: Step, variant: RuleSet.Variant): GameState =
        step.position ?: GameState.initial(rules = if (variant == RuleSet.Variant.NamNam) RuleSet.namNam else RuleSet.abapa)

    /** Whether a step starts with nothing left to play. */
    fun startsDone(step: Step): Boolean = step.requiredMove == null

    /** The line that names the step: "Step 2 of 7 · Sowing". Null when there is no such step. */
    fun turnDescription(index: Int, variant: RuleSet.Variant): String? {
        val all = steps(variant)
        val step = all.getOrNull(index) ?: return null
        return "Step ${index + 1} of ${all.size} · ${step.title}"
    }

    /** The house that glows: the one the step asks for, until it has been played. */
    fun highlightedHouse(step: Step, stepDone: Boolean): Int? = if (stepDone) null else step.requiredMove?.absoluteIndex

    /** Why a house cannot be played on step `index` showing `state`, for a quiet hint. Null if it can. */
    fun reasonHouseIsBlocked(house: Int, state: GameState, index: Int, stepDone: Boolean, variant: RuleSet.Variant): String? {
        if (state.isOver) return null
        val all = steps(variant)
        // A lesson step with nothing to play (or already played): say how to go on, not nothing.
        if (stepDone) return if (index + 1 < all.size) "Tap Next to carry on" else "Tap Play to start a game"
        val move = Move(state.sideToMove, house)
        if (state.owner(house) != state.sideToMove) {
            return if (state.rules.variant == RuleSet.Variant.NamNam) "That house is theirs this round" else "Not your house"
        }
        if (state.houses[house] == 0) return "Empty house"
        val required = all.getOrNull(index)?.requiredMove
        if (required != null && move != required) return "That's ${move.notation}. Tap the glowing house, ${required.notation}"
        if (state.isLegal(move)) return null
        if (state.sideIsEmpty(state.sideToMove.opponent)) return "You must give the other side seeds"
        return "Not allowed"
    }

    // endregion
}
