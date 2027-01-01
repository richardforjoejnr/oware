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
        #expect(held.player.drift < -12, "the wheels should turn while waiting")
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
                #expect(abs(c.offset) <= r.track.width / 2 - r.handling.halfWidth && c.speed <= 47 && c.distance > last[i])
                last[i] = c.distance
            }
            if r.phase == .finished { break }
        }
    }

    // MARK: Water

    /// The owner's report: "boost works sometimes and other times doesn't", "can't get a boost from left".
    @Test func drivingThroughAnyWaterAlwaysBoostsAtOnceFromEitherSide() {
        for (n, w) in Race().water.enumerated() { for side in [-1.8, 0, 1.8] {
            var r = racing()
            r.placeForTesting(distance: w.distance - 0.3, offset: min(5.8, max(-5.8, w.offset + side)), speed: 34)
            #expect(r.step(steer: 0).contains(.water(n)))
            #expect(r.player.speed > 41, "it should kick at once")
            for _ in 0..<60 { r.step(steer: 0) }
            #expect(r.player.speed > 46, "and last more than a second")
        } }
    }

    @Test func aVanInFrontNeverSpoilsTheBoost() {
        let w = Race().water[2]
        for side in [-1.5, 0, 1.5] {
            var r = racing(rivals: 1)
            r.placeForTesting(0, distance: w.distance - 0.3, offset: w.offset, speed: 34)
            r.placeForTesting(1, distance: w.distance + 6, offset: w.offset + side, speed: 32)
            for _ in 0..<80 { r.step(steer: 0); #expect(r.player.speed > 41) }
            #expect(r.player.distance > r.cars[1].distance + 3, "it should be past")
        }
    }

    @Test func missingTheWaterGivesNothingAndEveryLapHasItAgain() {
        let w = Race().water[0]
        var r = racing(); r.placeForTesting(distance: w.distance - 0.3, offset: w.offset + 2.3, speed: 34)
        #expect(!r.step(steer: 0).contains(.water(0)) && r.player.boost == 0)
        r.placeForTesting(distance: 1000 + w.distance - 0.3, offset: w.offset, speed: 34)
        #expect(r.step(steer: 0).contains(.water(0)))
    }

    @Test func waterIsReachableAndOnBothSides() {
        let water = Race().water
        #expect(water.allSatisfy { abs($0.offset) < 5 && $0.distance > 40 && $0.distance < 1000 })
        #expect(water.contains { $0.offset < -2 } && water.contains { $0.offset > 2 })
    }

    // MARK: Racing

    @Test func aGoodDriveTakesAboutAMinuteAndAHalf() {
        let (r, events) = drive()
        #expect((62...100).contains(r.time), "\(r.time)")
        #expect(events.last == .finish && events.contains(.lap(2)) && events.contains(.lap(3)))
        #expect(events.count { if case .water = $0 { true } else { false } } >= 13)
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
