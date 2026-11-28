import OwareAI
import OwareEngine

/// `games.json`: whole games as the houses played, with the fingerprint after every move. An
/// engine replays each from the opening and must agree at every step and at the end.
enum Games {
    struct Batch {
        let name: String
        let rules: RuleSet
        let count: Int
    }

    static let batches: [Batch] = [
        Batch(name: "abapa", rules: .abapa, count: 60),
        Batch(name: "nam-nam", rules: .namNam, count: 24),   // long games: about 600 moves each
        Batch(name: "abapa, grand slam not allowed", rules: RuleSet(grandSlam: .illegalMove), count: 12),
        Batch(name: "abapa, grand slam ends the game", rules: RuleSet(grandSlam: .captureEndsGame), count: 12),
        Batch(name: "abapa without the feeding rule", rules: RuleSet(mustFeed: false), count: 12),
        Batch(name: "nam-nam, three rounds at most", rules: RuleSet(variant: .namNam, maxRounds: 3), count: 12),
    ]

    struct Game {
        let name: String
        let rules: RuleSet
        let starter: Player
        var houses: [Int] = []
        var fingerprints: [String] = []
        var final: GameState

        var json: JSON {
            [
                "name": .string(name),
                "rules": rules.json,
                "starter": .string(starter.vectorName),
                "houses": .ints(houses),
                "fingerprints": .strings(fingerprints),
                "final": final.json,
            ]
        }
    }

    /// The opening with `starter` to move: what `OwareMatch` replays from.
    static func opening(rules: RuleSet, starter: Player) -> GameState {
        GameState(houses: Array(repeating: GameState.seedsPerHouse, count: GameState.houseCount), sideToMove: starter, rules: rules)
    }

    /// Even games are played at random. Odd games mostly take the move a two-move search likes,
    /// so they also end the way real games do.
    static func play(name: String, rules: RuleSet, starter: Player, searching: Bool, dice: inout Dice) -> Game {
        var state = opening(rules: rules, starter: starter)
        var game = Game(name: name, rules: rules, starter: starter, final: state)
        while !state.isOver {
            let legal = state.legalMoves()
            var move = dice.pick(legal)
            if searching, dice.below(4) != 0, let best = AIPlayer.analyse(state, depth: 2)?.move { move = best }
            guard case let .success(result) = state.playing(house: move.absoluteIndex) else {
                preconditionFailure("a legal move was refused")
            }
            state = result.state
            game.houses.append(move.absoluteIndex)
            game.fingerprints.append(state.fingerprint)
            precondition(game.houses.count < 100_000, "a game did not end")
        }
        game.final = state
        return game
    }

    static func all() -> [Game] {
        var games: [Game] = []
        for (b, batch) in batches.enumerated() {
            var dice = Dice(seed: 0x6A3E5 &+ UInt64(b))
            for i in 0..<batch.count {
                games.append(play(name: "\(batch.name), game \(i + 1)", rules: batch.rules,
                                  starter: i % 4 < 2 ? .south : .north, searching: i % 2 == 1, dice: &dice))
            }
        }
        return games
    }

    static func json() -> JSON {
        [
            "about": "Whole Oware games, replayed from the opening. See README.md in this folder.",
            "games": .array(all().map(\.json)),
        ]
    }
}
