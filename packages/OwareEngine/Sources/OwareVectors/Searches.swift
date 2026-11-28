import OwareAI
import OwareEngine

/// `ai.json`: what the computer player's search gives for a position, a set of weights and a fixed
/// depth, with no clock. A level's random slips are not here: they use Swift's own `random`
/// functions, which another language cannot be held to (docs/ANDROID.md §5.1).
enum Searches {
    static let depths = [1, 2, 3, 4]
    /// A few positions are also searched deeper, to cover the table of positions already seen.
    static let deepDepth = 7
    static let plies = [3, 8, 14, 21, 29, 38, 48, 60]

    struct Sample {
        let name: String
        let state: GameState
    }

    /// Positions from seeded games that mix random moves with searched ones.
    static func samples() -> [Sample] {
        var samples: [Sample] = []
        let sources: [(String, RuleSet, UInt64)] = [
            ("abapa", .abapa, 0xA1), ("abapa", .abapa, 0xA2), ("nam-nam", .namNam, 0xA3), ("nam-nam", .namNam, 0xA4),
        ]
        for (label, rules, seed) in sources {
            var dice = Dice(seed: seed)
            let game = Games.play(name: "", rules: rules, starter: seed % 2 == 0 ? .north : .south, searching: true, dice: &dice)
            var state = Games.opening(rules: rules, starter: game.starter)
            for (ply, house) in game.houses.enumerated() {
                if plies.contains(ply), state.legalMoves().count > 1 {
                    samples.append(Sample(name: "\(label), game \(seed - 0xA0), move \(ply)", state: state))
                }
                guard case let .success(result) = state.playing(house: house) else { preconditionFailure() }
                state = result.state
            }
        }
        return samples
    }

    static func search(_ state: GameState, _ personality: Personality, depth: Int) -> JSON {
        guard let found = AIPlayer.analyse(state, depth: depth, timeBudget: nil, weights: personality.weights) else {
            preconditionFailure("a position with moves has an answer")
        }
        return [
            "weights": .string(personality.name),
            "depth": .int(depth),
            "house": .int(found.move.absoluteIndex),
            "score": .int(found.score),
            "reached": .int(found.depth),
            "nodes": .int(found.nodes),
            "line": .ints(found.principalVariation.map(\.absoluteIndex)),
        ]
    }

    static func json() -> JSON {
        var cases: [JSON] = []
        for (i, sample) in samples().enumerated() {
            let state = sample.state
            var searches = depths.map { search(state, .balanced, depth: $0) }
            // Each other style of play on a share of the positions, at the depths the levels use.
            let other = Personality.all[1 + i % (Personality.all.count - 1)]
            searches += [2, 4].map { search(state, other, depth: $0) }
            if i % 6 == 0 { searches.append(search(state, .balanced, depth: deepDepth)) }
            cases.append([
                "name": .string(sample.name),
                "rules": state.rules.json,
                "state": state.json,
                "evaluation": .object(pairs: Personality.all.map {
                    ($0.name, .int(Evaluation.score(state, for: state.sideToMove, weights: $0.weights)))
                }),
                "searches": .array(searches),
            ])
        }

        // Numbers are strings: they do not fit in a JSON number.
        let seeds: [UInt64] = [0, 1, 2026, 0x9E37_79B9_7F4A_7C15, .max]
        let generator: [JSON] = seeds.map { seed in
            var generator = SeededGenerator(seed: seed)
            return ["seed": .string(String(seed)), "next": .strings((0..<5).map { _ in String(generator.next()) })]
        }

        return [
            "about": "The computer player's search at a fixed depth with no clock. See README.md in this folder.",
            "weights": .object(pairs: Personality.all.map { ($0.name, $0.weights.json) }),
            "cases": .array(cases),
            "seededGenerator": .array(generator),
        ]
    }
}

/// The rules vectors: JSON files any engine can be held to (shared/vectors/oware).
public enum RulesVectors {
    /// Every file, by name, as the engine writes it today.
    public static func files() -> [(name: String, json: JSON)] {
        [
            ("positions.json", Positions.json()),
            ("games.json", Games.json()),
            ("matches.json", Matches.json()),
            ("ai.json", Searches.json()),
        ]
    }
}
