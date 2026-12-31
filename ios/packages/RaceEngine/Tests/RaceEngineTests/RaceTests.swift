import Foundation
import Testing
@testable import RaceEngine

@Suite struct RaceTests {
    /// Runs a race to the end (or two minutes of it) and returns it with everything that happened.
    func drive(_ race: Race = Race(), steer: (Race) -> Double) -> (Race, [Race.Event]) {
        var race = race, events: [Race.Event] = []
        for _ in 0..<(180 * 60) where race.phase != .finished { events += race.step(steer: steer(race)) }
        return (race, events)
    }
    func racing() -> Race {
        var r = Race()
        while r.phase == .countdown { r.step(steer: 0) }
        return r
    }

    @Test func nothingMovesBeforeGo() {
        var r = Race(), counts: [Int] = []
        let start = r.car
        while r.phase == .countdown {
            counts.append(r.countdown)
            #expect(r.car == start)
            r.step(steer: 1)
        }
        #expect(r.ticks == 180 && r.time == 0)
        #expect(Set(counts) == [3, 2, 1])
    }

    @Test func aGoodDriveTakesAboutAMinuteAndAHalf() {
        let (r, events) = drive(steer: Autopilot.steer)
        #expect(r.phase == .finished)
        #expect((80...100).contains(r.time), "\(r.time)")
        #expect(events.filter { $0 == .lap(2) }.count == 1)
        #expect(events.last == .finish)
        #expect(events.filter { $0 == .boost }.count >= 4, "bends should pay")
    }

    /// Simple enough for anyone: even with no steering at all the van gets home, just slower.
    @Test func handsOffStillFinishes() {
        let (idle, _) = drive { _ in 0 }, (good, _) = drive(steer: Autopilot.steer)
        #expect(idle.phase == .finished)
        #expect(idle.time > good.time + 4, "steering should matter: \(idle.time) against \(good.time)")
        #expect(idle.time < 150)
    }

    @Test(arguments: [-1.0, 1.0, .nan, .infinity, 50])
    func theVanNeverLeavesTheRoadOrGoesBackwards(steer: Double) {
        var r = racing(), last = r.car.distance
        for _ in 0..<(60 * 60) {
            r.step(steer: steer)
            #expect(abs(r.car.offset) <= r.track.width / 2 - r.handling.halfWidth)
            #expect(r.car.distance > last && r.car.speed <= 31 && r.car.speed.isFinite)
            last = r.car.distance
        }
    }

    @Test func leftAndRightGoTheRightWay() {
        var l = racing(), r = racing()
        for _ in 0..<30 { l.step(steer: -1); r.step(steer: 1) }
        #expect(l.car.offset < 1 && r.car.offset > 3)
    }

    @Test func straightRoadsNeverChargeTheBoost() {
        var r = racing()
        for i in 0..<240 { r.step(steer: i / 20 % 2 == 0 ? 1 : -1); #expect(r.car.charge == 0) }   // Circle's straight
    }

    @Test func theInsideLineIsShorter() {
        func after10s(_ offset: Double) -> Double {
            var r = racing(); r.placeForTesting(distance: 230, offset: offset, speed: 25)
            for _ in 0..<60 { r.step(steer: 0); r.placeForTesting(distance: r.car.distance, offset: offset, speed: 25) }
            return r.car.distance
        }
        #expect(after10s(4) > after10s(-4) + 1)
    }

    @Test func theFinishIsTimedBetweenTicks() {
        var r = racing(); r.placeForTesting(distance: 2400 - 0.1, offset: 0, speed: 25)
        let before = r.time
        r.step(steer: 0)
        #expect(r.phase == .finished)
        #expect(abs(r.time - before - 0.1 / 25) < 0.0005)
        let done = r
        #expect(r.step(steer: 1) == [] && r.car == done.car && r.time == done.time)
    }

    @Test func theSameDrivingGivesTheSameRace() {
        let (a, x) = drive { sin(Double($0.ticks) * 0.05) }, (b, y) = drive { sin(Double($0.ticks) * 0.05) }
        #expect(a.car == b.car && a.time == b.time && x == y)
    }
}
