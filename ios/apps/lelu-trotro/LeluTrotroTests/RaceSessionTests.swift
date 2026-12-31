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

    func testEveryPressIsFeltDuringTheCountdown() {
        let s = RaceSession(defaults: defaults)
        s.steering.right = true
        for _ in 0..<12 { s.advance(1.0 / 60) }
        XCTAssertEqual(s.phase, .countdown)
        XCTAssertGreaterThan(s.shown(0).drift, 8, "the nose turns at once, so the press is seen to work")
    }

    func testClock() {
        XCTAssertEqual(RaceSession.clock(95.078), "1:35.07")
        XCTAssertEqual(RaceSession.clock(5.25, places: 1), "0:05.2")
        XCTAssertEqual(RaceSession.clock(0), "0:00.00")
    }
}
