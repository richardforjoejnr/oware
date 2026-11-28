import OwareAI
import OwareEngine

/// `positions.json`: named positions, each with every move from it. The Abapa ones are set up by
/// hand, one for each rule. The Nam-Nam ones are found by playing seeded random games until a
/// position shows the rule wanted, because relay sowing is too long to set up by hand reliably.
/// Either way the builder stops if a case does not show what its name says.
enum Positions {
    /// A position and all twelve houses tried from it.
    struct Probe {
        let state: GameState
        var results: [Int: MoveResult] = [:]
        var refused: [Int: MoveError] = [:]

        init(_ state: GameState) {
            self.state = state
            let legal = Set(state.legalMoves().map(\.absoluteIndex))
            for house in 0..<GameState.houseCount {
                switch state.playing(house: house) {
                case let .success(result):
                    precondition(legal.contains(house), "house \(house) can be played but is not listed as legal")
                    results[house] = result
                case let .failure(error):
                    precondition(!legal.contains(house), "house \(house) is listed as legal but is refused")
                    refused[house] = error
                }
            }
        }

        var mover: Player { state.sideToMove }

        /// The first house whose move satisfies `test`.
        func house(where test: (MoveResult) -> Bool) -> Int? {
            results.keys.sorted().first { test(results[$0]!) }
        }
    }

    struct Case {
        let name: String
        let probe: Probe
        /// The house whose move shows what the name says, when it is one move in particular.
        let see: Int?

        var json: JSON {
            let state = probe.state
            var members: [(String, JSON)] = [("name", .string(name))]
            if let see { members.append(("see", .int(see))) }
            members += [
                ("rules", state.rules.json),
                ("state", state.json),
                ("fingerprint", .string(state.fingerprint)),
                ("legalHouses", .ints(state.legalMoves().map(\.absoluteIndex))),
                ("after", .object(pairs: probe.results.keys.sorted().map { house in
                    let result = probe.results[house]!
                    return (String(house), [
                        "events": .array(result.events.map(\.json)),
                        "state": result.state.json,
                        "fingerprint": .string(result.state.fingerprint),
                    ])
                })),
                ("refused", .object(pairs: probe.refused.keys.sorted().map {
                    (String($0), .string(probe.refused[$0]!.vectorName))
                })),
            ]
            return .object(pairs: members)
        }
    }

    static func json() -> JSON {
        [
            "about": "Named Oware positions with every move from each. See README.md in this folder.",
            "cases": .array((abapa() + namNam()).map(\.json)),
        ]
    }

    // MARK: - Helpers for telling what a move did

    static func captures(_ result: MoveResult) -> [(house: Int, seeds: Int, by: Player)] {
        result.events.compactMap { if case let .capture(house, seeds, by) = $0 { return (house, seeds, by) } else { return nil } }
    }

    static func has(_ result: MoveResult, _ test: (MoveEvent) -> Bool) -> Bool { result.events.contains(where: test) }

    static func isRelay(_ event: MoveEvent) -> Bool { if case .relay = event { return true } else { return false } }
    static func isSweep(_ event: MoveEvent) -> Bool { if case .sweep = event { return true } else { return false } }
    static func isPickUp(_ event: MoveEvent) -> Bool { if case .pickUp = event { return true } else { return false } }
    static func isSkip(_ event: MoveEvent) -> Bool { if case .skipOrigin = event { return true } else { return false } }
    static func isForfeit(_ event: MoveEvent) -> Bool { if case .grandSlamForfeited = event { return true } else { return false } }

    static func roundOver(_ result: MoveResult) -> RoundResult? {
        for event in result.events { if case let .roundOver(round) = event { return round } }
        return nil
    }

    static func ended(_ result: MoveResult, _ reason: GameEndReason) -> Bool { result.state.outcome?.reason == reason }

    /// `state` with its repetition counts set so that the move from `house` reaches a position
    /// for the last time the rules allow.
    static func aboutToRepeat(_ state: GameState, house: Int) -> GameState {
        guard case let .success(result) = state.playing(house: house) else { preconditionFailure("house \(house) cannot be played") }
        var copy = state
        copy.positionCounts[result.state.positionKey] = state.rules.repetitionLimit - 1
        return copy
    }

    // MARK: - Abapa, set up by hand

    private static func position(
        _ houses: [Int], stores: [Int], toMove: Player = .south, rules: RuleSet = .abapa, moveNumber: Int = 20
    ) -> GameState {
        precondition(houses.reduce(0, +) + stores.reduce(0, +) == GameState.totalSeeds, "48 seeds")
        var state = GameState(houses: houses, stores: stores, sideToMove: toMove, rules: rules)
        state.moveNumber = moveNumber
        return state
    }

    private static func made(_ name: String, _ state: GameState, see: Int? = nil, shows: (Probe) -> Bool) -> Case {
        let probe = Probe(state)
        precondition(shows(probe), "\"\(name)\" does not show what its name says")
        return Case(name: name, probe: probe, see: see)
    }

    static func abapa() -> [Case] {
        var cases: [Case] = []

        cases.append(made("abapa: the opening", .initial(rules: .abapa)) { $0.results.count == 6 })

        let chain = [1, 0, 0, 0, 0, 2, 1, 2, 0, 0, 4, 0]
        cases.append(made("abapa: capture a three, then the two behind it", position(chain, stores: [14, 24]), see: 5) {
            captures($0.results[5]!).map(\.house) == [7, 6] && !$0.results[5]!.state.isOver
        })
        let winning = position(chain, stores: [20, 18])
        cases.append(made("abapa: a capture reaches 25 seeds and the game ends", winning, see: 5) {
            ended($0.results[5]!, .reachedWinningSeeds)
        })
        cases.append(made("abapa: the game is over, so every house is refused", Probe(winning).results[5]!.state) {
            $0.results.isEmpty && $0.refused.values.allSatisfy { $0 == .gameIsOver }
        })
        cases.append(made("abapa: the capture stops at a house that does not hold two or three",
                          position([0, 0, 0, 0, 0, 3, 1, 3, 1, 0, 4, 0], stores: [18, 18]), see: 5) {
            captures($0.results[5]!).map(\.house) == [8]
        })
        cases.append(made("abapa: the capture runs back to the first house of the row and stops there",
                          position([1, 2, 0, 4, 0, 0, 0, 0, 0, 0, 3, 2], stores: [18, 18], toMove: .north), see: 11) {
            captures($0.results[11]!).map(\.house) == [1, 0]
        })
        cases.append(made("abapa: a sowing that ends on the mover's own row captures nothing",
                          position([1, 1, 0, 0, 0, 8, 1, 1, 1, 1, 1, 1], stores: [16, 16]), see: 5) {
            captures($0.results[5]!).isEmpty && $0.results[5]!.state.houses[6...11].allSatisfy { $0 == 2 }
        })
        cases.append(made("abapa: twelve seeds go all the way round and skip the house they came from",
                          position([12, 1, 0, 0, 0, 0, 3, 3, 3, 3, 3, 3], stores: [9, 8]), see: 0) {
            has($0.results[0]!, isSkip) && $0.results[0]!.state.houses[0] == 0
        })

        let slam = [3, 0, 0, 0, 0, 2, 1, 1, 0, 0, 0, 0]
        cases.append(made("abapa: a grand slam is played but captures nothing (the default rule)",
                          position(slam, stores: [20, 21]), see: 5) {
            has($0.results[5]!, isForfeit) && captures($0.results[5]!).isEmpty
        })
        cases.append(made("abapa, grand slam not allowed: the move is refused",
                          position(slam, stores: [20, 21], rules: RuleSet(grandSlam: .illegalMove)), see: 5) {
            $0.refused[5] == .grandSlamNotAllowed
        })
        cases.append(made("abapa, grand slam ends the game: the mover takes the capture and their own row",
                          position(slam, stores: [20, 21], rules: RuleSet(grandSlam: .captureEndsGame)), see: 5) {
            ended($0.results[5]!, .grandSlam) && $0.results[5]!.state.stores == [27, 21]
        })

        cases.append(made("abapa: the other row is empty, so only moves that feed it are legal",
                          position([1, 0, 0, 0, 2, 1, 0, 0, 0, 0, 0, 0], stores: [22, 22]), see: 0) {
            $0.refused[0] == .mustFeedOpponent && $0.results.keys.sorted() == [4, 5]
        })
        cases.append(made("abapa: nobody can feed the empty row, so the mover keeps their seeds and the game ends",
                          position([1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0], stores: [23, 23]), see: 0) {
            ended($0.results[0]!, .opponentCouldNotBeFed) && !has($0.results[0]!, isPickUp)
        })
        cases.append(made("abapa without the feeding rule: the next player has no move and the mover takes what is left",
                          position([1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0], stores: [23, 23], rules: RuleSet(mustFeed: false)), see: 0) {
            ended($0.results[0]!, .noLegalMoves) && $0.results[0]!.state.stores == [25, 23]
        })

        let middle = [2, 3, 1, 0, 4, 1, 2, 0, 5, 1, 0, 3]
        cases.append(made("abapa: a position reached for the third time ends the game, here in a draw",
                          aboutToRepeat(position(middle, stores: [13, 13]), house: 0), see: 0) {
            ended($0.results[0]!, .repetition) && $0.results[0]!.state.outcome?.winner == nil
        })
        cases.append(made("abapa: a position reached for the third time, and the player with more seeds wins",
                          aboutToRepeat(position(middle, stores: [14, 12]), house: 0), see: 0) {
            ended($0.results[0]!, .repetition) && $0.results[0]!.state.outcome?.winner == .south
        })

        // Three ordinary positions from one seeded game, for breadth.
        var dice = Dice(seed: 0xA8A9A)
        var state = GameState.initial(rules: .abapa)
        var ply = 0
        while !state.isOver {
            if [9, 23, 41].contains(ply) {
                cases.append(made("abapa: an ordinary position, move \(ply) of a random game", state) { !$0.results.isEmpty })
            }
            guard case let .success(result) = state.playing(house: dice.pick(state.legalMoves()).absoluteIndex) else { break }
            state = result.state
            ply += 1
        }
        precondition(ply > 41, "the seeded game was too short for its three positions")
        return cases
    }

    // MARK: - Nam-Nam, found in seeded random games

    private struct Wanted {
        let name: String
        /// The house that shows it, or nil when this position does not. -1 means the position as a whole.
        let find: (Probe) -> Int?
    }

    private static func move(_ name: String, _ test: @escaping (Probe, MoveResult) -> Bool) -> Wanted {
        Wanted(name: name) { probe in probe.house { test(probe, $0) } }
    }

    private static func whole(_ name: String, _ test: @escaping (Probe) -> Bool) -> Wanted {
        Wanted(name: name) { test($0) ? -1 : nil }
    }

    private static func mined(rules: RuleSet, seed: UInt64, wanted: [Wanted]) -> [Case] {
        var found: [Case?] = Array(repeating: nil, count: wanted.count)
        var dice = Dice(seed: seed)
        var games = 0
        while found.contains(where: { $0 == nil }) {
            games += 1
            precondition(games <= 20_000, "not found in 20,000 games: \(zip(wanted, found).filter { $0.1 == nil }.map(\.0.name))")
            var state = GameState.initial(rules: rules)
            while !state.isOver {
                let probe = Probe(state)
                for (i, want) in wanted.enumerated() where found[i] == nil {
                    if let house = want.find(probe) {
                        found[i] = Case(name: want.name, probe: probe, see: house >= 0 ? house : nil)
                    }
                }
                state = probe.results[dice.pick(state.legalMoves()).absoluteIndex]!.state
            }
        }
        return found.map { $0! }
    }

    static func namNam() -> [Case] {
        var cases = [made("nam-nam: the opening", .initial(rules: .namNam)) { $0.results.count == 6 }]

        cases += mined(rules: .namNam, seed: 0x9A9A, wanted: [
            move("nam-nam: the last seed lands on seeds, which are lifted and sown on (a relay)") { _, r in
                has(r, isRelay) && captures(r).isEmpty && roundOver(r) == nil
            },
            move("nam-nam: a house on the mover's own territory reaches four during the sowing and the mover takes it") { p, r in
                roundOver(r) == nil && captures(r).contains { p.state.territory[$0.house] == p.mover && $0.by == p.mover }
            },
            move("nam-nam: a house on the other player's territory reaches four during the sowing and its owner takes it") { p, r in
                roundOver(r) == nil && captures(r).contains { $0.by != p.mover }
            },
            move("nam-nam: the last seed makes four on the other player's territory and the mover takes it") { p, r in
                roundOver(r) == nil && captures(r).contains { p.state.territory[$0.house] != p.mover && $0.by == p.mover }
            },
            move("nam-nam: a capture leaves four seeds on the board, the capturer takes them and the round ends") { _, r in
                roundOver(r) != nil && !has(r, isSweep) && !r.state.isOver
            },
            move("nam-nam: the round ends with a house to spare, which goes to the player who won more seeds") { _, r in
                guard let round = roundOver(r) else { return false }
                return round.southSeeds % GameState.seedsPerHouse != 0 && !r.state.isOver
            },
            move("nam-nam: the other player has nothing to sow, so the mover moves again") { p, r in
                !r.state.isOver && r.state.round == p.state.round && r.state.sideToMove == p.mover
            },
            whole("nam-nam: the other player has no seeds, so only moves that reach their territory are legal") { p in
                p.refused.values.contains(.mustFeedOpponent)
            },
            move("nam-nam: after the move nobody can be fed, so the player to move keeps their seeds and the round ends") { _, r in
                has(r, isPickUp) && has(r, isSweep) && roundOver(r) != nil
            },
            move("nam-nam: the sowing would go round for ever, so it stops where it first repeats") { _, r in
                // The last seed landed on seeds and was not lifted, though nothing was captured there.
                guard roundOver(r) == nil, let last = r.events.lastIndex(where: { if case .sow = $0 { return true } else { return false } }),
                      case let .sow(_, count) = r.events[last] else { return false }
                return count > 1 && last == r.events.count - 1
            },
            whole("nam-nam: the second round opens with the territory the first round settled") { p in
                p.state.round == 2 && p.state.positionCounts.count == 1 && p.state.territory != GameState.defaultTerritory
                    && p.state.houses.allSatisfy { $0 == GameState.seedsPerHouse }
            },
            move("nam-nam: one player owns all twelve houses and wins") { _, r in ended(r, .territory) },
        ])

        cases += mined(rules: RuleSet(variant: .namNam, maxRounds: 2), seed: 0x9A9B, wanted: [
            move("nam-nam, two rounds at most: the last round ends and the player with more houses wins") { _, r in
                ended(r, .roundLimit) && r.state.outcome?.winner != nil
            },
            move("nam-nam, two rounds at most: the last round ends with six houses each, a draw") { _, r in
                ended(r, .roundLimit) && r.state.outcome?.winner == nil
            },
        ])

        // Repetition, set up from the opening: the first house whose move leaves the round going.
        let opening = GameState.initial(rules: .namNam)
        let quiet = Probe(opening).house { roundOver($0) == nil }!
        cases.append(made("nam-nam: a position reached for the third time ends the round, each keeping their own territory",
                          aboutToRepeat(opening, house: quiet), see: quiet) {
            guard let result = $0.results[quiet] else { return false }
            return roundOver(result) != nil && result.events.filter(isSweep).count == 2
        })
        return cases
    }
}
