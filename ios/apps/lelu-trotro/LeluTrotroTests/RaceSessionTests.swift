import RaceEngine
import XCTest
@testable import LeluTrotro

@MainActor final class RaceSessionTests: XCTestCase {
    private var defaults: UserDefaults!
    private let suite = "RaceSessionTests"
    override func setUp() async throws { defaults = UserDefaults(suiteName: suite); defaults.removePersistentDomain(forName: suite) }

    private func finish(_ s: RaceSession, frame: Double = 1.0 / 60) { for _ in 0..<40_000 where s.phase != .finished { s.advance(frame) } }

    func testTheRaceIsTheSameAtAnyFrameRate() {
        let a = RaceSession(laps: 1, autopilot: true, defaults: defaults), b = RaceSession(laps: 1, autopilot: true, defaults: defaults)
        finish(a, frame: 1.0 / 120); finish(b, frame: 1.0 / 23)
        XCTAssertEqual(a.phase, .finished)
        XCTAssertEqual(a.time, b.time)
    }

    func testAHitchDoesNotThrowTheVanForward() {
        let s = RaceSession(defaults: defaults)
        for _ in 0..<300 { s.advance(1.0 / 60) }
        let before = s.race.player.distance
        s.advance(30)
        XCTAssertLessThan(s.race.player.distance - before, 5.5)
    }

    func testAnInterruptionPausesAndLetsGoOfTheWheel() {
        let s = RaceSession(defaults: defaults)
        s.steering.left = true
        s.interrupt()
        XCTAssertEqual(s.steering.value, 0)
        let before = s.race.ticks
        s.advance(0.05)
        XCTAssertEqual(s.race.ticks, before)
        s.paused = false; s.advance(0.05)
        XCTAssertGreaterThan(s.race.ticks, before)
    }

    func testBothSidesHeldIsStraightOn() {
        XCTAssertEqual(Steering(left: true, right: true).value, 0)
        XCTAssertEqual(Steering(left: true).value, -1)
        XCTAssertEqual(Steering(right: true).value, 1)
    }

    func testOnlyABetterTimeIsKept() {
        let slow = RaceSession(laps: 1, defaults: defaults); finish(slow)
        let first = slow.time
        XCTAssertEqual(RaceSession(defaults: defaults).best, first)
        XCTAssertFalse(slow.isNewBest, "a first finish is not a record broken")
        slow.restart()
        XCTAssertEqual(slow.phase, .countdown)
        for _ in 0..<40_000 where slow.phase != .finished { slow.steering = Steering(right: Driver.good.steer(car: 0, in: slow.race) > 0.3); slow.steering.left = Driver.good.steer(car: 0, in: slow.race) < -0.3; slow.advance(1.0 / 60) }
        XCTAssertLessThan(slow.time, first)
        XCTAssertTrue(slow.isNewBest)
        XCTAssertEqual(RaceSession(defaults: defaults).best, slow.time)
    }

    func testASlipstreamIsNamedAndFelt() {
        let s = RaceSession(defaults: defaults)
        var came = false
        s.onEvent = { if $0 == .slipstream { came = true } }
        // Sit behind whichever van is ahead until the push comes.
        for _ in 0..<3_000 where !came {
            let me = s.race.player, ahead = s.race.cars.dropFirst().filter { $0.distance > me.distance }.min { $0.distance < $1.distance }
            let way = (ahead?.offset ?? 0) - me.offset
            s.steering = Steering(left: way < -0.4, right: way > 0.4)
            let before = s.boosts
            s.advance(1.0 / 60)
            if came { XCTAssertEqual(s.boosting, .slipstream); XCTAssertEqual(s.boosts, before + 1) }
        }
        XCTAssertTrue(came)
        XCTAssertEqual(Boost.slipstream.words, "Slipstream!")
    }

    func testEveryPressIsFeltDuringTheCountdown() {
        let s = RaceSession(defaults: defaults)
        s.steering.right = true
        for _ in 0..<12 { s.advance(1.0 / 60) }
        XCTAssertEqual(s.phase, .countdown)
        XCTAssertGreaterThan(s.shown(0).drift, 8, "the nose turns at once, so the press is seen to work")
    }

    func testTheFinishIsSeenBeforeTheCard() {
        let s = RaceSession(laps: 1, autopilot: true, defaults: defaults)
        finish(s)
        XCTAssertFalse(s.showResult)
        XCTAssertNil(s.boosting, "the water sign does not stay up behind the card")
        let time = s.time, at = s.shown(0).distance
        for _ in 0..<60 { s.advance(1.0 / 60) }
        XCTAssertFalse(s.showResult)
        XCTAssertGreaterThan(s.shown(0).distance, at + 10, "the van rolls on over the line")
        for _ in 0..<120 { s.advance(1.0 / 60) }
        XCTAssertTrue(s.showResult)
        XCTAssertEqual(s.time, time)
        s.restart()
        XCTAssertFalse(s.showResult)
    }

    func testCarryingOnCountsDownBeforeTheVanMoves() {
        let s = RaceSession(defaults: defaults)
        for _ in 0..<300 { s.advance(1.0 / 60) }
        s.interrupt(); s.resume()
        let at = s.race.player.distance
        XCTAssertEqual(s.resuming, 3)
        for _ in 0..<60 { s.advance(1.0 / 60) }
        XCTAssertEqual(s.race.player.distance, at)
        for _ in 0..<60 { s.advance(1.0 / 60) }
        XCTAssertEqual(s.resuming, 0)
        XCTAssertGreaterThan(s.race.player.distance, at)
    }

    func testTheLastLapIsCalledOnceAndForAMoment() {
        let s = RaceSession(laps: 2, autopilot: true, defaults: defaults)
        var calls = 0, was = false, shown = 0
        for _ in 0..<40_000 where s.phase != .finished { s.advance(1.0 / 60); if s.lastLapCall { shown += 1; if !was { calls += 1 } }; was = s.lastLapCall }
        XCTAssertEqual(calls, 1)
        XCTAssertEqual(Double(shown) / 60, 2.2, accuracy: 0.2)
    }

    func testMedals() {
        XCTAssertEqual(RaceSession.Medal.earned(70), .gold)
        XCTAssertEqual(RaceSession.Medal.earned(79), .bronze)
        XCTAssertNil(RaceSession.Medal.earned(95))
        XCTAssertEqual(RaceSession.Medal.next(after: nil), .bronze)
        XCTAssertEqual(RaceSession.Medal.next(after: 79), .silver)
        XCTAssertNil(RaceSession.Medal.next(after: 70))
    }

    /// "A reason to race again": the best run comes back to race against, and a win opens faster rivals.
    func testTheBestRunIsKeptAndRacedAgainst() throws {
        let first = RaceSession(laps: 1, defaults: defaults)
        XCTAssertNil(first.ghostNow)
        for _ in 0..<40_000 where first.phase != .finished { let d = Driver.good.steer(car: 0, in: first.race); first.steering = Steering(left: d < -0.3, right: d > 0.3); first.advance(1.0 / 60) }
        let again = RaceSession(laps: 1, defaults: defaults)
        XCTAssertEqual(again.ghost, first.ghost)
        XCTAssertNil(again.ghostNow, "nothing is shown before go")
        // Rivals differ every race, so this one rubs along the barrier: slower whatever they do.
        again.steering.left = true
        for _ in 0..<1_200 { again.advance(1.0 / 60) }
        let g = try XCTUnwrap(again.ghostNow)
        XCTAssertGreaterThan(g.distance, again.race.player.distance, "the better run is ahead of one on the barrier")
        for _ in 0..<40_000 where again.phase != .finished { again.advance(1.0 / 60) }
        XCTAssertEqual(RaceSession(defaults: defaults).ghost, first.ghost, "a slower run does not replace it")
    }

    func testTheSplitIsShownForAMomentEachLap() {
        let s = RaceSession(laps: 2, autopilot: true, defaults: defaults)
        finish(s); s.restart()
        var seen: [Double] = []
        for _ in 0..<40_000 where s.phase != .finished { s.advance(1.0 / 60); if let x = s.split { seen.append(x) } }
        XCTAssertEqual(seen.max() ?? 9, 0, accuracy: 0.05)      // the same race: level with itself
        XCTAssertEqual(Double(seen.count) / 60, 3, accuracy: 0.2)
    }

    func testFasterRivalsOpenWithTheFirstWin() {
        XCTAssertFalse(RaceSession(defaults: defaults).race.quick)
        defaults.set(true, forKey: RaceSession.quickKey)
        XCTAssertTrue(RaceSession(defaults: defaults).race.quick)
        let s = RaceSession(laps: 3, autopilot: true, defaults: defaults)
        defaults.set(false, forKey: RaceSession.quickKey); s.restart(); finish(s)
        XCTAssertEqual(s.position, 1)
        XCTAssertTrue(s.opened)
    }

    func testTheRaceOfTheDayIsTheSameForEveryoneAndNewTomorrow() {
        let a = RaceSession(defaults: defaults), b = RaceSession(defaults: defaults), day = Date(timeIntervalSince1970: 1_800_000_000)
        defaults.set(true, forKey: RaceSession.quickKey)
        a.start(.today(day)); b.start(.today(day.addingTimeInterval(60)))
        XCTAssertFalse(a.race.quick, "a setting must not change the day's race")
        for _ in 0..<1200 { a.advance(1.0 / 60); b.advance(1.0 / 60) }
        XCTAssertEqual(a.race.cars, b.race.cars)
        XCTAssertEqual(a.light, b.light)
        XCTAssertNotEqual(RaceMode.today(day), RaceMode.today(day.addingTimeInterval(86_400)))
        finish(a)
        XCTAssertEqual(a.dailyBest, a.time)
        b.start(.today(day)); XCTAssertEqual(b.dailyBest, a.time)
        b.start(.today(day.addingTimeInterval(86_400))); XCTAssertNil(b.dailyBest)
    }

    func testPassingThePhoneIsFairAndLeavesYourOwnBestAlone() {
        let s = RaceSession(defaults: defaults)
        s.start(.pass(2)); finish(s)
        XCTAssertEqual(s.totalLaps, 2)
        let first = s.race.cars
        XCTAssertEqual(s.turns.count, 1)
        s.restart(); XCTAssertNotNil(s.ghost, "the next player chases the quickest so far")
        finish(s)
        XCTAssertEqual(s.race.cars, first, "the same rivals, and the same driving, give the same race")
        XCTAssertEqual(s.turns.count, 2)
        XCTAssertNil(RaceSession.savedBest(defaults))
        s.restart(); XCTAssertEqual(s.turns, []); XCTAssertNil(s.ghost)
        s.start(.free); XCTAssertEqual(s.totalLaps, 3)
    }

    func testTheMirroredRoadSwapsTheWheelAndNothingElse() {
        defaults.set(true, forKey: RaceSession.mirrorKey)
        let day = RaceSession(defaults: defaults); day.start(.today())
        XCTAssertFalse(day.mirrored, "a setting must not change the day's race")
        func after(_ mirrored: Bool, _ steering: Steering) {
            defaults.set(mirrored, forKey: RaceSession.mirrorKey)
            let s = RaceSession(autopilot: false, defaults: defaults); s.start(mirrored ? .free : .pass(2))
            XCTAssertEqual(s.mirrored, mirrored)
            for _ in 0..<(60 * 4) { s.advance(1.0 / 60) }
            let before = s.race.player.offset
            s.steering = steering
            for _ in 0..<15 { s.advance(1.0 / 60) }
            XCTAssertEqual(s.race.player.offset > before, steering.right != mirrored, "left on a flipped picture is the road's right")
        }
        after(true, Steering(left: true)); after(false, Steering(left: true)); after(true, Steering(right: true))
    }

    func testTheLightChangesFromRaceToRace() {
        let s = RaceSession(defaults: defaults)
        s.start(.free); var seen = [s.light]
        for _ in 0..<3 { s.restart(); seen.append(s.light) }
        XCTAssertEqual(seen, [.day, .evening, .day, .rain])
    }

    func testClock() {
        XCTAssertEqual(RaceSession.clock(95.078), "1:35.07")
        XCTAssertEqual(RaceSession.clock(5.25, places: 1), "0:05.2")
        XCTAssertEqual(RaceSession.clock(0), "0:00.00")
    }
}
