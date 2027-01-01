import Foundation
import Testing
@testable import RaceEngine

@Suite struct RaceTests {
    static func good(_ r: Race) -> Double { Driver.good.steer(car: 0, in: r) }

    /// Runs a race to the end and returns it with everything that happened.
    func drive(_ race: Race = Race(), steer: (Race) -> Double = RaceTests.good) -> (Race, [Race.Event]) {
        var race = race, events: [Race.Event] = []
        for _ in 0..<(240 * 60) where race.phase != .finished { events += race.step(steer: steer(race)) }
        return (race, events)
    }
    /// Drives as thumbs do: hard left, hard right or nothing, and a little late.
    func thumbs(_ race: Race, late: Int = 16, band: Double = 0.35) -> (Race, [Race.Event]) {
        var waiting = [Double](repeating: 0, count: late)
        return drive(race) { r in
            let want = Self.good(r); waiting.append(want > band ? 1 : want < -band ? -1 : 0)
            return waiting.removeFirst()
        }
    }
    func racing(rivals: Int = 0) -> Race {
        var r = Race(rivals: rivals)
        while r.phase == .countdown { r.step(steer: 0) }
        return r
    }

    // MARK: Start and steering

    @Test func nobodyMovesBeforeGo() {
        var r = Race(), counts: Set<Int> = []
        let start = r.cars.map { [$0.distance, $0.offset] }
        while r.phase == .countdown {
            counts.insert(r.countdown)
            #expect(r.cars.map { [$0.distance, $0.offset] } == start)
            r.step(steer: 1)
        }
        #expect(r.ticks == 180 && r.time == 0 && counts == [3, 2, 1])
    }

    /// The owner's report: "initial press is not always responsive".
    @Test func aThumbHeldBeforeGoCountsAtOnce() {
        var held = Race(rivals: 0)
        for _ in 0..<90 { held.step(steer: -1) }
        #expect(held.player.drift < -9, "the wheels should turn while waiting")
        while held.phase == .countdown { held.step(steer: -1) }
        let from = held.player.offset
        for _ in 0..<15 { held.step(steer: -1) }
        #expect(held.player.offset < from - 1, "a quarter of a second after go it should be moving over")
    }

    @Test func steeringAnswersWithinATenthOfASecondBothWays() {
        for way in [-1.0, 1] {
            var r = racing()
            r.placeForTesting(distance: 40, offset: 0, speed: 34)
            for _ in 0..<6 { r.step(steer: way) }
            #expect(r.player.offset * way > 0.4, "\(r.player.offset)")
        }
    }

    @Test(arguments: [-1.0, 1.0, .nan, .infinity, 50])
    func vansStayOnTheRoadAndGoForwards(steer: Double) {
        var r = racing(rivals: 3), last = r.cars.map(\.distance)
        for _ in 0..<(60 * 60) {
            r.step(steer: steer)
            for (i, c) in r.cars.enumerated() {
                let right = r.laneOpen && (204...340).contains(r.track.wrap(c.distance)) ? 12.35 : 5.75
                #expect(c.offset >= -5.75 && c.offset <= right + 0.001 && c.speed <= 54.1 && c.distance > last[i], "car \(i) at \(r.track.wrap(c.distance)), \(c.offset), \(c.speed)")
                last[i] = c.distance
            }
            if r.phase == .finished { break }
        }
    }

    // MARK: Treats

    /// The owner's report: "boost works sometimes and other times doesn't", "can't get a boost from left".
    @Test func everyTreatAlwaysPushesAtOnceFromEitherSide() {
        for (n, t) in Race().treats.enumerated() { for side in [-1.8, 0, 1.8] {
            var r = racing()
            r.placeForTesting(distance: 1000 + t.distance - 0.3, offset: t.inLane ? min(12.3, max(10.3, t.offset + side)) : min(5.7, max(-5.7, t.offset + side)), speed: 34)
            #expect(r.step(steer: 0).contains(.treat(n)))
            #expect(r.player.speed >= 34 + t.kind.push * 0.6, "it should kick at once")
            var top = 0.0, lasted = 0
            while r.player.boost > 0 { r.step(steer: 0); top = max(top, r.player.speed); lasted += 1 }
            #expect(top > 34 + t.kind.push - 1, "\(t.kind)")
            #expect(Double(lasted) / 60 > t.kind.time - 0.05)
        } }
    }

    /// Three things to go for, each worth it in its own way: fierce, everyday, lasting.
    @Test func theTreatsAreDifferentButFair() {
        #expect(Treat.Kind.kelewele.push > Treat.Kind.water.push && Treat.Kind.water.push > Treat.Kind.sobolo.push)
        #expect(Treat.Kind.kelewele.time < Treat.Kind.water.time && Treat.Kind.water.time < Treat.Kind.sobolo.time)
        let metres = Treat.Kind.allCases.map { $0.push * $0.time }
        #expect(metres.max()! < metres.min()! * 1.5, "\(metres)")
    }

    @Test func oneTreatOnTopOfAnotherIsNeverALoss() {
        let sobolo = Race().treats.firstIndex { $0.kind == .sobolo }!, t = Race().treats[sobolo]
        var r = racing(); r.placeForTesting(distance: t.distance - 0.3, offset: t.offset, speed: 34); r.step(steer: 0)
        let water = r.treats.first { $0.kind == .water }!
        for _ in 0..<5 { r.step(steer: 0) }
        let left = r.player.boost
        var both = r; both.moveForTesting(distance: water.distance - 0.3, offset: water.offset); both.step(steer: 0)
        #expect(both.player.boost >= left - 0.02 && both.player.push == 13)
    }

    @Test func aVanInFrontNeverSpoilsTheBoost() {
        let w = Race().treats.first { $0.kind == .water && $0.distance > 400 }!
        for side in [-1.5, 0, 1.5] {
            var r = racing(rivals: 1)
            r.placeForTesting(0, distance: w.distance - 0.3, offset: w.offset, speed: 34)
            r.placeForTesting(1, distance: w.distance + 6, offset: w.offset + side, speed: 32)
            for _ in 0..<80 { r.step(steer: 0); #expect(r.player.speed > 41) }
            #expect(r.player.distance > r.cars[1].distance + 3, "it should be past")
        }
    }

    @Test func missingATreatGivesNothingAndEveryLapHasItAgain() {
        let w = Race().treats[0]
        var r = racing(); r.placeForTesting(distance: w.distance - 0.3, offset: w.offset + 2.3, speed: 34)
        #expect(!r.step(steer: 0).contains(.treat(0)) && r.player.boost == 0)
        r.placeForTesting(distance: 1000 + w.distance - 0.3, offset: w.offset, speed: 34)
        #expect(r.step(steer: 0).contains(.treat(0)))
    }

    /// The plan: six waters a lap, and never more than about three seconds with nothing to choose.
    @Test func thereIsAlwaysSomethingToGoForOrGoRound() {
        let street = Street.circleToMakola
        #expect(street.treats.count { $0.kind == .water } == 6)
        #expect(street.treats.allSatisfy { ($0.inLane ? $0.offset > street.lane.inner + 1.25 : abs($0.offset) < 5) })
        #expect(street.treats.map(\.distance) == street.treats.map(\.distance).sorted())
        let all = (street.treats.filter { !$0.inLane }.map(\.distance) + street.standing.map(\.distance) + [street.stop.distance] + street.holes.map(\.distance) + [street.leaves.lowerBound]).sorted()
        let gaps = zip(all, all.dropFirst() + [all[0] + 1000]).map { $1 - $0 }
        #expect(gaps.max()! < 115, "\(gaps.max()!) m is more than three seconds")
    }

    @Test func nothingGoodLiesAgainstSomethingSolid() {
        let street = Street.circleToMakola
        for t in street.treats where !t.inLane {
            for b in street.standing where abs(b.distance - t.distance) < 14 { #expect(abs(b.offset - t.offset) > 4, "\(t) \(b)") }
            for h in street.holes where h.distance > t.distance - 12 && h.distance < t.distance + 3 { #expect(abs(h.offset - t.offset) > 2.5, "\(t) \(h)") }
        }
    }

    // MARK: Slipstream

    /// Player behind one rival on the festival straight, kept in line by hand. Returns the step the push came.
    private func follow(gap: Double, side: Double = 0, speed: Double = 34, steps: Int = 90) -> (Race, Int?) {
        var r = racing(rivals: 1)
        for n in 1...steps {
            r.placeSideForTesting(0, distance: 20 + Double(n) * 0.5, offset: side, speed: speed)
            r.placeSideForTesting(1, distance: 20 + gap + Double(n) * 0.5, offset: 0, speed: speed)
            if r.step(steer: 0).contains(.slipstream) { return (r, n) }
        }
        return (r, nil)
    }

    /// It must come every time, from either side, near or far, after the same wait.
    @Test(arguments: [6.0, 10, 17], [-1.4, 0, 1.4]) func aMomentBehindAnotherVanAlwaysGivesAPush(gap: Double, side: Double) {
        let (r, at) = follow(gap: gap, side: side)
        #expect(at.map { (41...44).contains($0) } == true, "\(String(describing: at))")
        #expect(r.player.speed >= 34 + r.handling.wakePush * 0.6 && r.player.boost > 1.2 && r.player.tow == 0)
    }

    @Test func noPushFromBesideTooFarBackOrCrawling() {
        #expect(follow(gap: 10, side: 2).1 == nil && follow(gap: 20).1 == nil && follow(gap: 10, speed: 12).1 == nil)
    }

    /// On the festival straight, where no water helps the rival away: follow, take the push, steer round.
    @Test func theSlipstreamTakesYouPast() {
        for side in [-0.8, 0, 0.8] {
            var r = racing(rivals: 1), steps = 0, came = false
            r.placeForTesting(0, distance: 880, offset: side, speed: 34); r.placeForTesting(1, distance: 889, offset: 0, speed: 34)
            while r.player.distance < r.cars[1].distance + 5, steps < 300 {
                let want = r.cars[1].offset + (came ? (r.cars[1].offset > 0 ? -2.7 : 2.7) : side)
                came = r.step(steer: min(1, max(-1, (want - r.player.offset) * 0.6))).contains(.slipstream) || came; steps += 1
            }
            #expect(came && steps < 240, "from \(side): \(came), \(steps) steps")
        }
    }

    /// Thumbs wobble: a moment out of line loses a little, and a long one loses it all.
    @Test func aWobbleDoesNotLoseTheSlipstream() {
        var (r, _) = follow(gap: 10, steps: 33)
        let had = r.player.tow
        for n in 1...30 {
            r.placeSideForTesting(0, distance: 50 + Double(n) * 0.5, offset: 3, speed: 34); r.placeSideForTesting(1, distance: 60 + Double(n) * 0.5, offset: 0, speed: 34)
            r.step(steer: 0)
            if n == 6 { #expect(r.player.tow > had * 0.6) }
        }
        #expect(had > 0.7 && r.player.tow == 0)
    }

    // MARK: On the road

    /// Straight into the lorry, the cart and the waiting tro-tro: a knock, then past it. Never stuck.
    @Test(arguments: [0, 1, 2], [-1.0, 0, 1]) func nothingSolidStopsAVan(which: Int, side: Double) {
        var r = racing()
        let b = r.blocks[which]
        r.placeForTesting(distance: b.distance - 14, offset: min(5.7, max(-5.7, b.offset + side)), speed: 34)
        var knocks = 0, deepest = 0.0
        for _ in 0..<110 {
            knocks += r.step(steer: 0.12).count { if case .bump = $0 { true } else { false } }
            let along = abs(r.player.distance - b.distance) - r.handling.vanLength / 2 - b.halfLength, across = abs(r.player.offset - b.offset) - r.handling.vanWidth / 2 - b.halfWidth
            deepest = max(deepest, min(-along, -across))
        }
        #expect((1...2).contains(knocks), "\(knocks) knocks")
        #expect(deepest < 1.6, "drove \(deepest) m into it")
        #expect(r.player.distance > b.distance + 18, "stuck at \(r.player.distance - b.distance)")
    }

    @Test func aHoleSlowsButNeverWastesATreat() {
        let hole = Street.circleToMakola.holes[0]
        var r = racing(); r.placeForTesting(distance: hole.distance - 0.3, offset: hole.offset, speed: 34)
        #expect(r.step(steer: 0).contains(.hole))
        for _ in 0..<12 { r.step(steer: 0) }
        #expect(r.player.speed < 31 && r.player.speed > 26)
        let t = r.treats.first { $0.kind == .water }!
        r.placeForTesting(distance: t.distance - 0.3, offset: t.offset, speed: 34); r.step(steer: 0)
        r.moveForTesting(distance: hole.distance - 0.3, offset: hole.offset)
        #expect(r.step(steer: 0).contains(.hole))
        for _ in 0..<12 { r.step(steer: 0); #expect(r.player.speed > 41) }
    }

    /// It drives ahead, moves over and stops, smoothly, in the same place each lap; on the first it is there already.
    @Test func theTrotroPullsInAheadOfThePlayer() {
        var r = racing()
        #expect(r.blocks[2].distance == r.street.stop.distance && r.blocks[2].offset == r.street.stop.offset)
        r.placeForTesting(distance: 960, offset: -5, speed: 34)
        var last = r.blocks[2], stoppedAt: Double?
        #expect(last.distance < r.street.stop.distance - 40 && abs(last.offset - 1.4) < 0.1)
        while r.player.distance < 1150 {
            r.step(steer: -0.1); let b = r.blocks[2]
            #expect(b.distance >= last.distance - 1e-9 && b.distance - last.distance < 0.5 && abs(b.offset - last.offset) < 0.15)
            if r.pulledIn == 1, stoppedAt == nil { stoppedAt = r.street.stop.distance + 1000 - r.player.distance }
            last = b
        }
        #expect(stoppedAt! > 35, "it should be out of the way more than a second before the player: \(stoppedAt!) m")
    }

    // MARK: The market lane

    private func market(_ offset: Double, lap: Double, steer: (Race) -> Double) -> (ticks: Int, deepest: Double, scrapes: Int) {
        var r = racing(), ticks = 0, deepest = 0.0, scrapes = 0
        r.placeForTesting(distance: lap * 1000 + 190, offset: offset, speed: 34)
        while r.player.distance < lap * 1000 + 360 { scrapes += r.step(steer: steer(r)).count { $0 == .scrape }; ticks += 1; deepest = max(deepest, r.player.offset) }
        return (ticks, deepest, scrapes)
    }
    private func holding(_ at: Double) -> (Race) -> Double { { r in
        let s = r.track.wrap(r.player.distance), bend = r.track.place(at: s).curvature, want = s > 298 && at > 7 ? 4 : at
        return min(1, max(-1, (want - r.player.offset) * 0.45 + bend * r.player.speed * r.player.speed * 0.12 / r.handling.steering))
    } }

    @Test func theLaneIsShutOnTheFirstLapAndAShortCutAfterThat() {
        let first = market(5.7, lap: 0, steer: holding(11.3)), lane = market(5.7, lap: 1, steer: holding(11.3)), road = market(5.7, lap: 1, steer: holding(2))
        #expect(first.deepest <= 5.76)
        #expect(lane.deepest > 10.25 && lane.scrapes <= 1, "\(lane)")
        #expect(lane.ticks < road.ticks - 20, "the lane saves \(road.ticks - lane.ticks) ticks")
    }

    /// Missing the way in, or hugging the stalls, slides along them: no van is ever caught or thrown.
    @Test(arguments: [-1.0, -0.3, 0, 0.3, 1]) func theStallsNeverCatchAVan(steer: Double) {
        for start in stride(from: -5.0, through: 5.5, by: 1.5) {
            var r = racing(); r.placeForTesting(distance: 1205, offset: start, speed: 34)
            var last = r.player.offset
            var steps = 0
            while r.player.distance < 1345, steps < 600 { r.step(steer: steer); steps += 1; #expect(abs(r.player.offset - last) < 0.75); last = r.player.offset }
            #expect(r.player.distance >= 1345 && r.player.offset <= 5.76, "from \(start): \(r.player.distance) \(r.player.offset)")
        }
    }

    // MARK: Racing your best

    @Test func aGhostDrivesExactlyWhereThePlayerDid() {
        var r = Race(seed: 3), ghost = Ghost(), truth: [(Double, Double, Double)] = []
        while r.phase != .finished { r.step(steer: Self.good(r)); if r.phase != .countdown { ghost.record(r.player, step: r.ticks - 180); truth.append((r.time, r.player.distance, r.player.offset)) } }
        for (time, distance, offset) in truth.dropLast(12) {
            let g = ghost.place(at: time)!
            #expect(abs(g.distance - distance) < 0.6 && abs(g.offset - offset) < 0.9)
        }
        #expect(abs(ghost.time(at: 2000)! - truth.first { $0.1 >= 2000 }!.0) < 0.03)
        #expect(ghost.time(at: 9000) == nil && Ghost().place(at: 1) == nil)
        #expect(ghost.distances.count < 900, "small enough to keep: \(ghost.distances.count)")
        #expect(try! JSONDecoder().decode(Ghost.self, from: JSONEncoder().encode(ghost)) == ghost)
    }

    @Test func fasterRivalsAreHarderButCanBeBeaten() {
        func wins(quick: Bool) -> Int { (1...96).count { thumbs(Race(quick: quick, seed: UInt64($0)), late: 12, band: 0.25).0.position == 1 } }
        let easy = wins(quick: false), hard = wins(quick: true)
        #expect(hard < easy - 5 && hard >= 16, "won \(easy) and \(hard) of 96")
    }

    /// Somebody good enough to lead should still be chased, not left alone on the road.
    @Test func theLeaderIsChased() {
        let alone = (1...24).map { seed in
            var r = Race(seed: UInt64(seed)), now = 0, longest = 0
            while r.phase != .finished {
                r.step(steer: Self.good(r))
                now = r.phase == .racing && r.cars.dropFirst().allSatisfy { abs($0.distance - r.player.distance) > 40 } ? now + 1 : 0
                longest = max(longest, now)
            }
            return Double(longest) / 60
        }.sorted()
        #expect(alone[12] < 15, "nobody within 40 m for \(alone[12]) s in an ordinary race")
    }

    /// Thumbs are all or nothing and a little late. Such a driver should not live on the barriers.
    @Test func thumbsCanHoldTheRoad() {
        let scrapes = (1...12).reduce(0) { $0 + thumbs(Race(seed: UInt64($1))).1.count { $0 == .scrape } }
        #expect(scrapes / 12 <= 16, "\(scrapes / 12) a race")
    }

    // MARK: Racing

    @Test func aGoodDriveTakesAboutAMinuteAndAHalf() {
        let (r, events) = drive()
        #expect((62...100).contains(r.time), "\(r.time)")
        #expect(events.last == .finish && events.contains(.lap(2)) && events.contains(.lap(3)))
        #expect(events.count { if case .treat = $0 { true } else { false } } >= 18)
    }

    /// Easy to win once you steer for the water; hard to win by doing nothing; never the same twice.
    @Test func theRivalsAreWorthRacing() {
        var wins = 0, idlePlaces: [Int] = [], bestRivals: Set<Int> = [], overtakes = 0
        for seed in 1...24 {
            var r = Race(seed: UInt64(seed)), place = 4
            for _ in 0..<(240 * 60) where r.phase != .finished { r.step(steer: Self.good(r)); if r.position != place { overtakes += 1; place = r.position } }
            wins += r.position == 1 ? 1 : 0
            bestRivals.insert((1...3).max { r.cars[$0].distance < r.cars[$1].distance }!)
            idlePlaces.append(drive(Race(seed: UInt64(seed))) { _ in 0 }.0.position)
        }
        #expect(wins >= 18, "a good drive won \(wins) of 24")
        #expect(idlePlaces.allSatisfy { $0 >= 3 }, "no steering came \(idlePlaces)")
        #expect(bestRivals.count >= 2, "always the same rival: \(bestRivals)")
        #expect(overtakes >= 24 * 3, "\(overtakes) changes of place in 24 races")
    }

    @Test func handsOffStillFinishes() {
        let idle = drive { _ in 0 }.0
        #expect(idle.phase == .finished && idle.time < 150)
    }

    @Test func vansDoNotDriveThroughEachOther() {
        var r = racing(rivals: 1)
        r.placeForTesting(0, distance: 40, offset: 0, speed: 47); r.placeForTesting(1, distance: 48, offset: 0, speed: 25)
        var bumped = false
        for _ in 0..<60 {
            bumped = r.step(steer: 0).contains { if case .bump = $0 { true } else { false } } || bumped
            let a = r.cars[0], b = r.cars[1]
            #expect(abs(a.distance - b.distance) > 2.2 || abs(a.offset - b.offset) > 1.0)
        }
        #expect(bumped)
        #expect(r.cars.allSatisfy { $0.speed > 15 }, "a bump should not stop anyone")
    }

    /// Leaning on the van beside you moves it over; the two never drive through each other.
    @Test(arguments: [-1.0, 1.0]) func steeringIntoTheVanBesideYouDoesNotGoThroughIt(side: Double) {
        var r = racing(rivals: 1)
        r.placeForTesting(0, distance: 20, offset: 0, speed: 34); r.placeForTesting(1, distance: 20.5, offset: side * 2.5, speed: 34)
        for _ in 0..<90 {
            r.step(steer: side)
            let a = r.cars[0], b = r.cars[1]
            guard abs(a.distance - b.distance) < 2.5 else { break }
            #expect((b.offset - a.offset) * side > r.handling.vanWidth - 0.3)
        }
    }

    @Test func positionCountsVansAheadThenFreezesAtTheLine() {
        var r = racing(rivals: 3)
        #expect(r.position == 4)
        r.placeForTesting(0, distance: 3000 - 0.1, offset: 0, speed: 34)
        r.placeForTesting(1, distance: 3000 - 0.05, offset: 4, speed: 34)
        r.step(steer: 0)
        #expect(r.phase == .finished && r.position == 2)
    }

    @Test func theFinishIsTimedBetweenTicks() {
        var r = racing(); r.placeForTesting(distance: 3000 - 0.1, offset: 0, speed: 34)
        let before = r.time
        r.step(steer: 0)
        #expect(abs(r.time - before - 0.1 / 34) < 0.0005)
        let done = r.cars
        #expect(r.step(steer: 1) == [] && r.cars == done)
    }

    @Test func afterTheFlagEveryoneRollsOnButNothingIsDecidedAgain() {
        var (r, _) = drive()
        let time = r.time, place = r.position, at = r.cars.map(\.distance)
        for _ in 0..<240 { r.rollOut() }
        #expect(r.time == time && r.position == place && r.phase == .finished)
        #expect(zip(r.cars, at).allSatisfy { $0.distance > $1 + 30 })
        #expect(r.player.speed < 22, "the player eases off")
    }

    @Test func leaningOnAVanKnocksNowAndThenNotAllTheTime() {
        var knocks = 0, r = racing(rivals: 1)
        r.placeForTesting(0, distance: 20, offset: 0, speed: 34); r.placeForTesting(1, distance: 20.5, offset: 2.4, speed: 34)
        for i in 0..<120 { knocks += r.step(steer: i % 10 < 5 ? 1 : -1).count { if case .bump = $0 { true } else { false } } }
        #expect((1...4).contains(knocks), "\(knocks) in two seconds")
    }

    /// No unseen help: a rival that is far behind and has no water is barely quicker than the player.
    @Test func rivalsOnlyGoFastOnWater() {
        for seed in 1...6 {
            var r = Race(seed: UInt64(seed)), dry = [0, 0, 0, 0]
            while r.phase != .finished {
                r.step(steer: Self.good(r))
                for i in 1...3 { dry[i] = r.cars[i].boost > 0 ? 0 : dry[i] + 1; if dry[i] > 90 { #expect(r.cars[i].speed <= 34 * 1.03 + 0.01) } }
            }
        }
    }

    @Test func theInsideLineIsShorter() {
        func after1s(_ offset: Double) -> Double {
            let track = Track.circleToMakola, bend = stride(from: 0.0, to: 1000, by: 1).max { track.place(at: $0).curvature < track.place(at: $1).curvature }! - 17
            var r = racing(); r.placeForTesting(distance: bend, offset: offset, speed: 34)
            for _ in 0..<60 { r.step(steer: 0); r.placeForTesting(distance: r.player.distance, offset: offset, speed: 34) }
            return r.player.distance
        }
        #expect(after1s(4.5) > after1s(-4.5) + 1)
    }

    @Test func tyresSlideOnBendsBothWaysAndAtTheStartButNotOnStraights() {
        var r = racing(), left = 0.0, right = 0.0
        for _ in 0..<12 { r.step(steer: 0) }
        #expect(abs(r.player.slide) > 0.3, "wheels spin off the line")
        r.placeForTesting(distance: 40, offset: 0, speed: 34)
        for _ in 0..<30 { r.step(steer: 0) }
        #expect(abs(r.player.slide) < 0.05)
        while r.player.distance < 1000 { r.step(steer: Self.good(r)); left = min(left, r.player.slide); right = max(right, r.player.slide) }
        #expect(left < -0.5 && right > 0.5, "\(left) \(right)")
    }

    @Test func theSameSeedAndDrivingGiveTheSameRace() {
        let (a, x) = drive(Race(seed: 7)), (b, y) = drive(Race(seed: 7)), (c, _) = drive(Race(seed: 8))
        #expect(a.cars == b.cars && x == y)
        #expect(a.cars != c.cars)
    }
}
