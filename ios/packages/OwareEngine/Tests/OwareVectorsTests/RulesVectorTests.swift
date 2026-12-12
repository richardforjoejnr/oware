import Foundation
import Testing
import OwareAI
import OwareEngine
@testable import OwareVectors

/// The rules vectors in `shared/vectors/oware`: JSON any engine can be held to. The Kotlin engine
/// for Android reads the same files (docs/ANDROID.md §5.1).
///
/// Two kinds of test. The first: the engine still writes these files. The rest read a file the
/// way another engine must, building each position from the JSON alone, so a file that leaves
/// out something a move depends on fails here and not later in Kotlin.
///
/// If a test fails after a rule change that was meant, run `swift run -c release oware vectors`
/// in ios/packages/OwareEngine and commit the files with the change. Never edit them by hand.
@Suite("Rules vectors match shared/vectors/oware")
struct RulesVectorTests {
    // MARK: - The engine still writes the files

    @Test func theEngineStillWritesEveryFile() throws {
        let written = RulesVectors.files()
        #expect(written.map(\.name) == VectorFiles.names)
        for file in written {
            let now = try Value(file.json)
            let committed = try VectorFiles.read(file.name)
            #expect(now == committed, "\(file.name) is not what the engine writes today")
        }
    }

    @Test(arguments: VectorFiles.names)
    func foundationReadsTheFile(_ name: String) throws {
        let data = try VectorFiles.data(name)
        _ = try JSONSerialization.jsonObject(with: data)
    }

    // MARK: - Reading a file as another engine would

    static func rules(_ value: Value) throws -> RuleSet {
        RuleSet(
            variant: try #require(RuleSet.Variant(rawValue: value["variant"].string)),
            grandSlam: try #require(RuleSet.GrandSlamRule(rawValue: value["grandSlam"].string)),
            mustFeed: value["mustFeed"].bool,
            winningSeeds: value["winningSeeds"].int,
            repetitionLimit: value["repetitionLimit"].int,
            maxRounds: value["maxRounds"].int
        )
    }

    static func player(_ value: Value) throws -> Player {
        switch value.string {
        case "south": return .south
        case "north": return .north
        default: throw Value.Malformed(description: "not a player: \(value)")
        }
    }

    static func state(_ value: Value, rules: RuleSet) throws -> GameState {
        let territory = try value["territory"].string.map { try #require(Player(label: String($0))) }
        var state = GameState(houses: value["houses"].ints, stores: value["stores"].ints,
                              sideToMove: try player(value["toMove"]), rules: rules, territory: territory)
        state.moveNumber = value["moveNumber"].int
        state.round = value["round"].int
        state.roundHistory = value["roundHistory"].array.map {
            RoundResult(round: $0["round"].int, southSeeds: $0["southSeeds"].int, northSeeds: $0["northSeeds"].int,
                        southHouses: $0["southHouses"].int, northHouses: $0["northHouses"].int)
        }
        state.positionCounts = value["positionCounts"].members.mapValues(\.int)
        let outcome = value["outcome"]
        if !outcome.isNull {
            let reason = try #require(GameEndReason(rawValue: outcome["reason"].string))
            state.outcome = outcome["winner"].isNull ? .draw(reason) : .win(try player(outcome["winner"]), reason)
        }
        return state
    }

    @Test func everyPositionGivesTheMovesAndResultsTheFileSays() throws {
        let cases = try VectorFiles.read("positions.json")["cases"].array
        #expect(cases.count >= 30)
        for entry in cases {
            let name = entry["name"].string
            let state = try Self.state(entry["state"], rules: Self.rules(entry["rules"]))
            // The state read from the file is the whole state: written again, it is the same.
            let again = try Value(state.json)
            #expect(again == entry["state"], "\(name): the state")
            #expect(state.fingerprint == entry["fingerprint"].string, "\(name): the fingerprint")
            #expect(state.legalMoves().map(\.absoluteIndex) == entry["legalHouses"].ints, "\(name): legal houses")

            let after = entry["after"].members, refused = entry["refused"].members
            #expect(after.count + refused.count == GameState.houseCount, "\(name): every house is accounted for")
            #expect(Set(after.keys) == Set(entry["legalHouses"].ints.map(String.init)), "\(name): a result for each legal house")
            for house in 0..<GameState.houseCount {
                switch state.playing(house: house) {
                case let .success(result):
                    let expected = after[String(house)] ?? .null
                    let events = try Value(.array(result.events.map(\.json)))
                    let next = try Value(result.state.json)
                    #expect(events == expected["events"], "\(name), house \(house): the events")
                    #expect(next == expected["state"], "\(name), house \(house): the state after")
                    #expect(.string(result.state.fingerprint) == expected["fingerprint"], "\(name), house \(house): the fingerprint after")
                case let .failure(error):
                    #expect(.string(error.vectorName) == refused[String(house)] ?? .null, "\(name), house \(house): refused")
                }
            }
        }
    }

    /// The positions are there to show the rules. If one of these stops appearing, a rule has
    /// lost its example.
    @Test func thePositionsShowEveryKindOfEventEndingAndRefusal() throws {
        var events: Set<String> = [], endings: Set<String> = [], refusals: Set<String> = []
        for entry in try VectorFiles.read("positions.json")["cases"].array {
            for (_, result) in entry["after"].members {
                for event in result["events"].array { events.insert(event["type"].string) }
                let outcome = result["state"]["outcome"]
                if !outcome.isNull { endings.insert(outcome["reason"].string) }
            }
            for (_, reason) in entry["refused"].members { refusals.insert(reason.string) }
        }
        #expect(events == ["pickUp", "sow", "skipOrigin", "relay", "capture", "grandSlamForfeited", "sweep", "roundOver", "gameOver"])
        // Not here: boardEmpty (the engine never gives it) and agreement (not the result of a move).
        #expect(endings == ["reachedWinningSeeds", "opponentCouldNotBeFed", "repetition", "noLegalMoves", "grandSlam",
                            "territory", "roundLimit"])
        // Not here: notYourTurn (a vector's move is always made by the player to move).
        #expect(refusals == ["gameIsOver", "notYourHouse", "emptyHouse", "mustFeedOpponent", "grandSlamNotAllowed"])
    }

    @Test func everyGameReplaysToTheSameFingerprints() throws {
        let games = try VectorFiles.read("games.json")["games"].array
        #expect(games.count == Games.batches.reduce(0) { $0 + $1.count })
        var endings: Set<String> = []
        for game in games {
            let name = game["name"].string
            let rules = try Self.rules(game["rules"])
            var state = Games.opening(rules: rules, starter: try Self.player(game["starter"]))
            let houses = game["houses"].ints, fingerprints = game["fingerprints"].array.map(\.string)
            #expect(houses.count == fingerprints.count, "\(name)")
            for (ply, house) in houses.enumerated() {
                guard case let .success(result) = state.playing(house: house) else {
                    Issue.record("\(name): move \(ply), house \(house), is refused")
                    break
                }
                state = result.state
                guard state.fingerprint == fingerprints[ply] else {
                    Issue.record("\(name): the fingerprint after move \(ply) differs")
                    break
                }
            }
            let final = try Value(state.json)
            #expect(final == game["final"], "\(name): the final position")
            #expect(state.isOver, "\(name): the game is played to its end")
            endings.insert(state.outcome?.reason.rawValue ?? "")
        }
        #expect(endings.isSuperset(of: ["reachedWinningSeeds", "repetition", "territory", "roundLimit"]))
    }

    // MARK: - Matches

    static func match(_ value: Value) throws -> OwareMatch {
        try OwareMatch.decode(Data(value.json.text().utf8))
    }

    static func intent(_ value: Value) throws -> OwareIntent {
        switch value["type"].string {
        case "play": return .play(house: value["house"].int, ply: value["ply"].isNull ? nil : value["ply"].int)
        case "resign": return .resign
        case "rematch": return .rematch
        default: throw Value.Malformed(description: "not a request: \(value)")
        }
    }

    @Test func aMatchIsReadOrRefusedAsTheFileSays() throws {
        let entries = try VectorFiles.read("matches.json")["reading"].array
        #expect(entries.count == 9)
        for entry in entries {
            let name = entry["name"].string, expect = entry["expect"]
            var read: OwareMatch?
            let refused = Matches.failure { read = try Self.match(entry["match"]) }
            if let refused {
                let refusal = try Value(Matches.refusal(refused))
                #expect(refusal == expect, "\(name)")
                continue
            }
            let match = try #require(read)
            let state = try match.state()
            let written = try Value(state.json)
            #expect(.string(match.starter.vectorName) == expect["starter"], "\(name): who starts")
            #expect(.int(match.game) == expect["game"], "\(name): which game")
            #expect(written == expect["state"], "\(name): the position")
            #expect(.string(state.fingerprint) == expect["fingerprint"], "\(name): the fingerprint")
            // What the app sends is what the file holds (keys in any order).
            if entry["match"]["version"].int == OwareMatch.formatVersion {
                let sent = try Value(text: String(decoding: match.encoded(), as: UTF8.self))
                #expect(sent == entry["match"], "\(name): written back the same")
            }
        }
    }

    @Test func aRequestChangesTheMatchOrIsRefusedAsTheFileSays() throws {
        let entries = try VectorFiles.read("matches.json")["requests"].array
        #expect(entries.count == 14)
        var refusals: Set<String> = []
        for entry in entries {
            let name = entry["name"].string, expect = entry["expect"]
            let match = try Self.match(entry["match"])
            let intent = try Self.intent(entry["intent"]), from = try Self.player(entry["from"])
            var next: OwareMatch?
            if let refused = Matches.failure({ next = try match.applying(intent, from: from) }) {
                let refusal = try Value(Matches.refusal(refused))
                #expect(refusal == expect, "\(name)")
                refusals.insert(expect["refused"].string)
                continue
            }
            let got = try #require(next)
            #expect(.int(got.game) == expect["game"], "\(name): which game")
            #expect(.int(got.starter.rawValue) == expect["starter"], "\(name): who starts")
            #expect(got.houses == expect["houses"].ints, "\(name): the houses played")
            #expect((got.matchID == match.matchID) == expect["sameMatchID"].bool, "\(name): the match ID")
            #expect((got.resignedBy.map { Value.int($0.rawValue) } ?? .null) == expect["resignedBy"], "\(name): who resigned")
        }
        #expect(refusals == ["notYourTurn", "notThisTurn", "illegalMove", "gameIsOver", "gameNotOver"])
    }

    @Test func oneCopyOfAMatchReplacesAnotherAsTheFileSays() throws {
        let entries = try VectorFiles.read("matches.json")["replacing"].array
        #expect(entries.count == 10)
        for entry in entries {
            let candidate = try Self.match(entry["candidate"]), current = try Self.match(entry["current"])
            #expect(candidate.supersedes(current) == entry["supersedes"].bool, "\(entry["name"].string)")
        }
    }

    // MARK: - The computer player

    @Test func theSearchGivesTheMoveAndScoreTheFileSays() throws {
        let file = try VectorFiles.read("ai.json")
        let weights = file["weights"].members.mapValues {
            EvaluationWeights(store: $0["store"].int, material: $0["material"].int, mobility: $0["mobility"].int,
                              vulnerability: $0["vulnerability"].int, kroo: $0["kroo"].int, emptyHouses: $0["emptyHouses"].int)
        }
        #expect(Set(weights.keys) == Set(Personality.all.map(\.name)))
        let cases = file["cases"].array
        #expect(cases.count >= 20)
        for entry in cases {
            let name = entry["name"].string
            let state = try Self.state(entry["state"], rules: Self.rules(entry["rules"]))
            for (style, score) in entry["evaluation"].members {
                let own = try #require(weights[style])
                #expect(Evaluation.score(state, for: state.sideToMove, weights: own) == score.int, "\(name): \(style) evaluation")
            }
            for search in entry["searches"].array {
                let own = try #require(weights[search["weights"].string])
                let depth = search["depth"].int
                let found = try #require(AIPlayer.analyse(state, depth: depth, timeBudget: nil, weights: own))
                let what = "\(name), \(search["weights"].string), depth \(depth)"
                #expect(found.move.absoluteIndex == search["house"].int, "\(what): the house")
                #expect(found.score == search["score"].int, "\(what): the score")
                #expect(found.depth == search["reached"].int, "\(what): the depth reached")
                #expect(found.nodes == search["nodes"].int, "\(what): positions looked at")
                #expect(found.principalVariation.map(\.absoluteIndex) == search["line"].ints, "\(what): the line")
            }
        }
    }

    @Test func theSeededGeneratorGivesTheNumbersTheFileSays() throws {
        let entries = try VectorFiles.read("ai.json")["seededGenerator"].array
        #expect(entries.count == 5)
        for entry in entries {
            var generator = SeededGenerator(seed: try #require(UInt64(entry["seed"].string)))
            let numbers = (0..<5).map { _ in String(generator.next()) }
            #expect(numbers == entry["next"].array.map(\.string), "seed \(entry["seed"].string)")
        }
    }
}
