package com.richardforjoe.oware.engine

/**
 * Pure, UI-independent Oware rules: Abapa (tournament) and Nam-Nam (relay, fours, rounds). The
 * twin of `GameState.swift`; both are held to shared/vectors/oware.
 *
 * Houses 0–5 are the south row (A1–A6), 6–11 the north row (B1–B6), in sowing order. Under Abapa
 * each player owns their row. Under Nam-Nam ownership is [territory], which moves between rounds.
 * The board always holds 48 seeds across houses and stores.
 *
 * A state never changes: [applying] gives the next one. (The Swift engine changes a copy in
 * place; the steps here are in the same order.)
 */
data class GameState(
    val houses: List<Int>,
    val stores: List<Int>,
    val sideToMove: Player,
    val rules: RuleSet,
    /** Number of moves played so far (across rounds). */
    val moveNumber: Int,
    /** Set once the game has ended. */
    val outcome: GameOutcome?,
    /** How many times each position (houses and side to move) has occurred this round. */
    val positionCounts: Map<String, Int>,
    val lastMove: Move?,
    /** Owner of each house. Fixed rows under Abapa; changes between Nam-Nam rounds. */
    val territory: List<Player>,
    /** 1-based round number (always 1 under Abapa). */
    val round: Int,
    /** Nam-Nam: the rounds completed so far. */
    val roundHistory: List<RoundResult>,
) {
    init {
        require(houses.size == HOUSE_COUNT) { "Oware has 12 houses" }
        require(stores.size == 2) { "Two players, two stores" }
        require(territory.size == HOUSE_COUNT) { "one owner per house" }
        require(houses.all { it >= 0 } && stores.all { it >= 0 }) { "no negative seeds" }
    }

    companion object {
        const val HOUSE_COUNT = 12
        const val SEEDS_PER_HOUSE = 4
        const val TOTAL_SEEDS = HOUSE_COUNT * SEEDS_PER_HOUSE

        val defaultTerritory: List<Player> = List(HOUSE_COUNT) { if (it < 6) Player.South else Player.North }

        /** Backstop for relay chains. The real guard is the repeat check in `simulateNamNam`. */
        internal const val MAX_RELAY_LAPS = 500

        /** A position at the start of a round: no moves played, seen once. */
        fun of(
            houses: List<Int>,
            stores: List<Int> = listOf(0, 0),
            sideToMove: Player = Player.South,
            rules: RuleSet = RuleSet.abapa,
            territory: List<Player> = defaultTerritory,
        ): GameState {
            val state = GameState(
                houses = houses,
                stores = stores,
                sideToMove = sideToMove,
                rules = rules,
                moveNumber = 0,
                outcome = null,
                positionCounts = emptyMap(),
                lastMove = null,
                territory = if (rules.variant == RuleSet.Variant.NamNam) territory else defaultTerritory,
                round = 1,
                roundHistory = emptyList(),
            )
            return state.copy(positionCounts = mapOf(state.positionKey to 1))
        }

        /** The standard opening: four seeds in every house. */
        fun initial(rules: RuleSet = RuleSet.abapa, sideToMove: Player = Player.South): GameState =
            of(List(HOUSE_COUNT) { SEEDS_PER_HOUSE }, sideToMove = sideToMove, rules = rules)
    }

    // region Queries

    val isOver: Boolean get() = outcome != null
    val seedsOnBoard: Int get() = houses.sum()
    val totalSeeds: Int get() = seedsOnBoard + stores.sum()

    fun seeds(house: Int): Int = houses[house]
    fun store(player: Player): Int = stores[player.rawValue]

    /** Who owns a house right now. */
    fun owner(house: Int): Player = territory[house]

    /** The houses a player owns, in board order. */
    fun housesOf(player: Player): List<Int> = (0 until HOUSE_COUNT).filter { territory[it] == player }
    fun seedsOnSide(player: Player): Int = housesOf(player).sumOf { houses[it] }
    fun sideIsEmpty(player: Player): Boolean = seedsOnSide(player) == 0

    /** Compact key for repetition detection. */
    val positionKey: String get() = houses.joinToString(",") + "|" + sideToMove.label

    // endregion
    // region Legal moves

    /**
     * Moves the side to move may play right now, honouring the feeding obligation and (Abapa, if
     * configured) the illegal-grand-slam rule. Empty when the game is over.
     */
    fun legalMoves(): List<Move> {
        if (isOver) return emptyList()
        val player = sideToMove
        val candidates = housesOf(player).filter { houses[it] > 0 }.map { Move(player, it) }

        var moves = candidates
        if (rules.mustFeed && sideIsEmpty(player.opponent)) {
            val feeding = candidates.filter { sowingReachesOpponent(it) }
            if (feeding.isNotEmpty()) moves = feeding
            // If no move can feed, every move is "legal" but applying one ends the game instead.
        }
        if (rules.variant == RuleSet.Variant.Abapa && rules.grandSlam == RuleSet.GrandSlamRule.IllegalMove) {
            moves = moves.filter { !isGrandSlam(simulateSowing(it)) }
        }
        return moves
    }

    fun isLegal(move: Move): Boolean = move in legalMoves()

    /** True if the whole sowing (including relay laps) drops a seed on a house the opponent owns. */
    internal fun sowingReachesOpponent(move: Move): Boolean {
        val opponent = move.player.opponent
        val steps = if (rules.variant == RuleSet.Variant.NamNam) simulateNamNam(move).steps else simulateSowing(move).steps
        return steps.any { it is SowStep.Dropped && territory[it.house] == opponent }
    }

    // endregion
    // region Applying moves

    /** The move played: its events in order and the state after. Throws [MoveException] if it is refused. */
    fun applying(move: Move): MoveResult {
        if (isOver) throw MoveException(MoveError.GameIsOver)
        if (move.player != sideToMove) throw MoveException(MoveError.NotYourTurn)
        if (territory[move.absoluteIndex] != move.player) throw MoveException(MoveError.NotYourHouse)
        if (houses[move.absoluteIndex] <= 0) throw MoveException(MoveError.EmptyHouse)

        val mover = move.player
        val opponentWasEmpty = sideIsEmpty(mover.opponent)

        // Feeding obligation.
        if (rules.mustFeed && opponentWasEmpty && !sowingReachesOpponent(move)) {
            val anyFeeding = housesOf(mover).any { houses[it] > 0 && sowingReachesOpponent(Move(mover, it)) }
            if (anyFeeding) throw MoveException(MoveError.MustFeedOpponent)
            // Nobody can be fed: the mover keeps the seeds on their territory and the round or game ends.
            val events = mutableListOf<MoveEvent>()
            val swept = sweep(mover, events)
            val ended = if (rules.variant == RuleSet.Variant.NamNam) {
                swept.endRound(events)
            } else {
                swept.finish(GameEndReason.OpponentCouldNotBeFed, events)
            }
            return MoveResult(move, events, ended)
        }

        val events = mutableListOf<MoveEvent>()
        val next = if (rules.variant == RuleSet.Variant.NamNam) applyNamNam(move, events) else applyAbapa(move, events)
        return MoveResult(move, events, next)
    }

    /** Both players agree the game is going in circles: each keeps their own side. */
    fun endingByAgreement(): Pair<GameState, List<MoveEvent>> {
        if (isOver) return this to emptyList()
        val events = mutableListOf<MoveEvent>()
        val swept = sweep(Player.South, events).sweep(Player.North, events)
        val ended = if (rules.variant == RuleSet.Variant.NamNam) swept.endRound(events) else swept.finish(GameEndReason.Agreement, events)
        return ended to events
    }

    // endregion
    // region Abapa

    private fun applyAbapa(move: Move, events: MutableList<MoveEvent>): GameState {
        val mover = move.player
        val opponent = mover.opponent

        // Sow.
        val origin = move.absoluteIndex
        val sowing = simulateSowing(move)
        if (rules.grandSlam == RuleSet.GrandSlamRule.IllegalMove && isGrandSlam(sowing)) {
            throw MoveException(MoveError.GrandSlamNotAllowed)
        }
        events += MoveEvent.PickUp(origin, houses[origin])
        val board = sowing.houses.toMutableList()
        val won = stores.toMutableList()
        for (step in sowing.steps) {
            when (step) {
                is SowStep.Dropped -> events += MoveEvent.Sow(step.house, step.count)
                SowStep.Skipped -> events += MoveEvent.SkipOrigin(origin)
                is SowStep.Relayed, is SowStep.Captured -> Unit   // Abapa sowing never produces these
            }
        }

        // Capture.
        val captured = sowing.captured
        if (captured.isNotEmpty()) {
            val grandSlam = isGrandSlam(sowing)
            if (grandSlam && rules.grandSlam == RuleSet.GrandSlamRule.ForfeitCapture) {
                events += MoveEvent.GrandSlamForfeited(mover, captured)
            } else {
                for (house in captured) {
                    val seeds = board[house]
                    board[house] = 0
                    won[mover.rawValue] += seeds
                    events += MoveEvent.Capture(house, seeds, mover)
                }
                if (grandSlam && rules.grandSlam == RuleSet.GrandSlamRule.CaptureEndsGame) {
                    return copy(houses = board, stores = won).sweep(mover, events).finish(GameEndReason.GrandSlam, events)
                }
            }
        }

        // Bookkeeping.
        val next = copy(houses = board, stores = won, moveNumber = moveNumber + 1, lastMove = move, sideToMove = opponent)

        // Terminal checks.
        if (won[mover.rawValue] >= rules.winningSeeds) {
            return next.finish(GameEndReason.ReachedWinningSeeds, events)
        }
        if (next.legalMoves().isEmpty()) {
            // The new side to move is stuck. If they have no seeds at all, the last mover takes
            // what is left; otherwise (illegal-grand-slam edge case) each keeps their own side.
            val swept = if (next.sideIsEmpty(next.sideToMove)) {
                next.sweep(mover, events)
            } else {
                next.sweep(Player.South, events).sweep(Player.North, events)
            }
            return swept.finish(GameEndReason.NoLegalMoves, events)
        }
        val counted = next.countingPosition()
        if (counted.positionCounts.getValue(counted.positionKey) >= rules.repetitionLimit) {
            return counted.sweep(Player.South, events).sweep(Player.North, events).finish(GameEndReason.Repetition, events)
        }
        return counted
    }

    // endregion
    // region Nam-Nam

    private fun applyNamNam(move: Move, events: MutableList<MoveEvent>): GameState {
        val mover = move.player
        val opponent = mover.opponent

        val origin = move.absoluteIndex
        val sim = simulateNamNam(move)
        events += MoveEvent.PickUp(origin, houses[origin])
        var lapOrigin = origin
        for (step in sim.steps) {
            when (step) {
                is SowStep.Dropped -> events += MoveEvent.Sow(step.house, step.count)
                SowStep.Skipped -> events += MoveEvent.SkipOrigin(lapOrigin)
                is SowStep.Relayed -> {
                    events += MoveEvent.Relay(step.house, step.seeds)
                    lapOrigin = step.house
                }
                is SowStep.Captured -> events += MoveEvent.Capture(step.house, step.seeds, step.by)
            }
        }

        val sown = copy(houses = sim.houses, stores = sim.stores, moveNumber = moveNumber + 1, lastMove = move)
        if (sown.seedsOnBoard == 0) return sown.endRound(events)

        // The other player moves next, unless they have nothing to move, in which case the mover
        // must sow again to feed them (or, if that is impossible, the round ends).
        val next = sown.copy(sideToMove = if (sown.sideIsEmpty(opponent)) mover else opponent)
        val legal = next.legalMoves()
        if (legal.isEmpty() || (next.sideIsEmpty(opponent) && legal.none { next.sowingReachesOpponent(it) })) {
            return next.sweep(next.sideToMove, events).endRound(events)
        }
        val counted = next.countingPosition()
        if (counted.positionCounts.getValue(counted.positionKey) >= rules.repetitionLimit) {
            return counted.sweep(Player.South, events).sweep(Player.North, events).endRound(events)
        }
        return counted
    }

    /**
     * Settle a Nam-Nam round: seeds won become houses owned next round; the game ends when one
     * player owns them all (or the round cap is reached).
     */
    private fun endRound(events: MutableList<MoveEvent>): GameState {
        val south = stores[Player.South.rawValue]
        val north = stores[Player.North.rawValue]
        var southHouses = south / SEEDS_PER_HOUSE
        var northHouses = north / SEEDS_PER_HOUSE
        // Remainders sum to 0 or 4, so at most one house is left over. It goes to the player who
        // won more seeds this round.
        if (HOUSE_COUNT - southHouses - northHouses == 1) {
            if (south > north) southHouses += 1 else northHouses += 1
        }
        val result = RoundResult(round, south, north, southHouses, northHouses)
        val settled = copy(roundHistory = roundHistory + result)
        events += MoveEvent.RoundOver(result)

        if (southHouses == HOUSE_COUNT || northHouses == HOUSE_COUNT) {
            val won = GameOutcome.Win(if (southHouses == HOUSE_COUNT) Player.South else Player.North, GameEndReason.Territory)
            events += MoveEvent.GameOver(won)
            return settled.copy(outcome = won)
        }
        if (round >= rules.maxRounds) {
            val ended: GameOutcome = if (southHouses == northHouses) {
                GameOutcome.Draw(GameEndReason.RoundLimit)
            } else {
                GameOutcome.Win(if (southHouses > northHouses) Player.South else Player.North, GameEndReason.RoundLimit)
            }
            events += MoveEvent.GameOver(ended)
            return settled.copy(outcome = ended)
        }
        // Next round: the new territory runs from A1 in sowing order; the other player starts.
        val opened = settled.copy(
            territory = List(HOUSE_COUNT) { if (it < southHouses) Player.South else Player.North },
            houses = List(HOUSE_COUNT) { SEEDS_PER_HOUSE },
            stores = listOf(0, 0),
            round = round + 1,
            sideToMove = if ((round + 1) % 2 == 1) Player.South else Player.North,
        )
        return opened.copy(positionCounts = mapOf(opened.positionKey to 1))
    }

    // endregion
    // region Internals

    internal sealed interface SowStep {
        data class Dropped(val house: Int, val count: Int) : SowStep
        data object Skipped : SowStep
        data class Relayed(val house: Int, val seeds: Int) : SowStep
        data class Captured(val house: Int, val seeds: Int, val by: Player) : SowStep
    }

    internal data class Sowing(
        val houses: List<Int>,
        val stores: List<Int>,
        val steps: List<SowStep>,
        val lastHouse: Int,
        /** Abapa: opponent houses captured, in capture order (last-sown house first, walking backwards). */
        val captured: List<Int>,
        val mover: Player,
    )

    /** Abapa: one lap, captures computed but not applied (grand-slam handling happens in apply). */
    internal fun simulateSowing(move: Move): Sowing {
        val origin = move.absoluteIndex
        val board = houses.toIntArray()
        var seeds = board[origin]
        board[origin] = 0
        val steps = mutableListOf<SowStep>()
        var index = origin
        while (seeds > 0) {
            index = (index + 1) % HOUSE_COUNT
            if (index == origin) {
                steps += SowStep.Skipped
                continue
            }
            board[index] += 1
            seeds -= 1
            steps += SowStep.Dropped(index, board[index])
        }

        val captured = mutableListOf<Int>()
        val opponent = move.player.opponent
        var walk = index
        while (walk >= 0 && territory[walk] == opponent && (board[walk] == 2 || board[walk] == 3)) {
            captured += walk
            walk -= 1
        }
        return Sowing(board.toList(), stores, steps, index, captured, move.player)
    }

    /** Nam-Nam: relay laps with captures on fours applied as they happen, plus the last-four rule. */
    internal fun simulateNamNam(move: Move): Sowing {
        val mover = move.player
        val board = houses.toIntArray()
        val won = stores.toIntArray()
        val steps = mutableListOf<SowStep>()
        var origin = move.absoluteIndex
        var seeds = board[origin]
        board[origin] = 0
        var index = origin
        var laps = 0
        // Relay positions already seen (board and the house about to be lifted). Seeing one again
        // means the sowing would go round for ever, so the turn ends there instead.
        val relayPositions = HashSet<List<Int>>()

        sowing@ while (true) {
            while (seeds > 0) {
                index = (index + 1) % HOUSE_COUNT
                if (index == origin) {
                    steps += SowStep.Skipped
                    continue
                }
                board[index] += 1
                seeds -= 1
                steps += SowStep.Dropped(index, board[index])
                if (board[index] == SEEDS_PER_HOUSE) {
                    // A four: the owner of the house takes it, unless it is the sower's last seed
                    // on the opponent's territory, which the sower takes.
                    val owner = territory[index]
                    val by = if (owner == mover) mover else if (seeds == 0) mover else owner
                    board[index] = 0
                    won[by.rawValue] += SEEDS_PER_HOUSE
                    steps += SowStep.Captured(index, SEEDS_PER_HOUSE, by)
                    if (board.sum() + seeds == SEEDS_PER_HOUSE) {
                        // The penultimate four has gone; the last four (on the board or still in
                        // hand) go to the same player.
                        for (house in 0 until HOUSE_COUNT) {
                            if (board[house] > 0) {
                                steps += SowStep.Captured(house, board[house], by)
                                won[by.rawValue] += board[house]
                                board[house] = 0
                            }
                        }
                        won[by.rawValue] += seeds
                        seeds = 0
                        break@sowing
                    }
                }
            }
            // An empty landing (a house that was empty, or one just captured) ends the turn.
            if (board[index] <= 1 || laps >= MAX_RELAY_LAPS) break
            if (!relayPositions.add(board.toList() + index)) break
            laps += 1
            seeds = board[index]
            board[index] = 0
            origin = index
            steps += SowStep.Relayed(index, seeds)
        }
        return Sowing(board.toList(), won.toList(), steps, index, emptyList(), mover)
    }

    /** Abapa: a grand slam captures every seed on the opponent's side. */
    internal fun isGrandSlam(sowing: Sowing): Boolean {
        if (sowing.captured.isEmpty()) return false
        val remaining = housesOf(sowing.mover.opponent).filter { it !in sowing.captured }.sumOf { sowing.houses[it] }
        return remaining == 0
    }

    /** This position seen once more. */
    private fun countingPosition(): GameState {
        val key = positionKey
        return copy(positionCounts = positionCounts + (key to (positionCounts[key] ?: 0) + 1))
    }

    private fun sweep(player: Player, events: MutableList<MoveEvent>): GameState {
        val seeds = seedsOnSide(player)
        if (seeds <= 0) return this
        val owned = housesOf(player).toSet()
        events += MoveEvent.Sweep(player, seeds)
        return copy(
            houses = houses.mapIndexed { house, count -> if (house in owned) 0 else count },
            stores = stores.mapIndexed { index, count -> if (index == player.rawValue) count + seeds else count },
        )
    }

    private fun finish(reason: GameEndReason, events: MutableList<MoveEvent>): GameState {
        val south = stores[Player.South.rawValue]
        val north = stores[Player.North.rawValue]
        val result: GameOutcome = when {
            south > north -> GameOutcome.Win(Player.South, reason)
            north > south -> GameOutcome.Win(Player.North, reason)
            else -> GameOutcome.Draw(reason)
        }
        events += MoveEvent.GameOver(result)
        return copy(outcome = result)
    }

    // endregion

    /**
     * A short code for this position, the same on every phone and platform: two phones compare it
     * to check they hold the same game. FNV-1a (64-bit) over a fixed text. The "v1" names the
     * format: change it on purpose, in both engines, never by accident.
     */
    val fingerprint: String
        get() {
            val outcomeText = when (val o = outcome) {
                null -> "-"
                is GameOutcome.Win -> "win:${o.player.label}:${o.reason.rawValue}"
                is GameOutcome.Draw -> "draw:${o.reason.rawValue}"
            }
            val text = listOf(
                "v1",
                rules.variant.rawValue,
                moveNumber.toString(),
                sideToMove.label,
                houses.joinToString(","),
                stores.joinToString(","),
                territory.joinToString("") { it.label },
                round.toString(),
                outcomeText,
            ).joinToString("|")
            var hash = 0xcbf29ce484222325uL
            for (byte in text.toByteArray(Charsets.UTF_8)) {
                hash = hash xor (byte.toULong() and 0xFFuL)
                hash *= 0x00000100000001b3uL
            }
            return hash.toString(16).padStart(16, '0')
        }
}
