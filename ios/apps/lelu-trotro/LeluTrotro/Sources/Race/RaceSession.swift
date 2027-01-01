import Foundation
import RaceEngine

/// Which side of the screen is being held. Both together, or neither, is straight on.
struct Steering: Equatable {
    var left = false, right = false
    var value: Double { (right ? 1 : 0) - (left ? 1 : 0) }
}

/// Runs one race in real time: turns uneven screen frames into even engine steps, and keeps what the
/// screen shows. The engine decides everything; this only carries its news.
@MainActor @Observable final class RaceSession {
    private(set) var phase = Race.Phase.countdown
    private(set) var countdown = Race.countdownSeconds
    private(set) var lap = 1
    private(set) var time = 0.0
    private(set) var position = 4
    /// Kilometres an hour, in steps of two so it can be read.
    private(set) var speed = 0
    private(set) var boosting = false
    private(set) var best: Double?
    private(set) var isNewBest = false
    /// Go up by one each time, to set off a tap in the hand.
    private(set) var boosts = 0
    private(set) var knocks = 0
    var paused = false
    var steering = Steering()

    @ObservationIgnored private(set) var race: Race
    @ObservationIgnored private var previous: [Car]
    /// The last water the player drove through, so it can vanish.
    @ObservationIgnored private(set) var taken: Int?
    @ObservationIgnored var onEvent: ((Race.Event) -> Void)?
    @ObservationIgnored private var owed = 0.0
    @ObservationIgnored private let laps: Int
    @ObservationIgnored private let autopilot: Bool
    @ObservationIgnored let speedUp: Double
    @ObservationIgnored private let defaults: UserDefaults
    private static let bestKey = "best.circleToMakola.eight.3laps"

    init(laps: Int = 3, autopilot: Bool = false, speedUp: Double = 1, defaults: UserDefaults = .standard) {
        self.laps = laps; self.autopilot = autopilot; self.speedUp = speedUp; self.defaults = defaults
        race = Race(laps: laps, seed: autopilot ? 1 : .random(in: 1...(.max)))
        previous = race.cars
        best = Self.savedBest(defaults)
    }

    static func savedBest(_ defaults: UserDefaults = .standard) -> Double? {
        let saved = defaults.double(forKey: bestKey)
        return saved > 0 ? saved : nil
    }

    var totalLaps: Int { laps }

    func restart() {
        race = Race(laps: laps, seed: autopilot ? 1 : .random(in: 1...(.max)))
        previous = race.cars; owed = 0; taken = nil; paused = false; isNewBest = false; steering = Steering()
        publish()
    }

    /// Leaving the app or taking a call: stop, and let go of the wheel.
    func interrupt() {
        steering = Steering()
        if phase != .finished { paused = true }
    }

    func advance(_ seconds: Double) {
        guard !paused, phase != .finished, seconds.isFinite, seconds > 0 else { return }
        owed += min(seconds, 0.1) * speedUp      // after a hitch the race waits, it does not leap ahead
        while owed >= Race.tick, race.phase != .finished {
            owed -= Race.tick
            previous = race.cars
            for event in race.step(steer: autopilot ? Driver.good.steer(car: 0, in: race) : steering.value) { handle(event) }
        }
        publish()
    }

    /// A van between two engine steps, so it glides on any screen.
    func shown(_ i: Int) -> (distance: Double, offset: Double, drift: Double, speed: Double, slide: Double) {
        let t = race.phase == .finished ? 1 : owed / Race.tick, a = previous[i], b = race.cars[i]
        func mix(_ x: Double, _ y: Double) -> Double { x + (y - x) * t }
        return (mix(a.distance, b.distance), mix(a.offset, b.offset), mix(a.drift, b.drift), mix(a.speed, b.speed), mix(a.slide, b.slide))
    }

    private func handle(_ event: Race.Event) {
        onEvent?(event)
        switch event {
        case .water(let n): boosts += 1; taken = n
        case .scrape, .bump: knocks += 1
        case .finish:
            guard let t = race.player.finish else { return }
            if best.map({ t < $0 }) ?? true {
                isNewBest = best != nil
                best = t
                if !autopilot { defaults.set(t, forKey: Self.bestKey) }
            }
        case .go, .lap: break
        }
    }

    /// Only what changed, so the overlay is not redrawn 60 times a second for nothing.
    private func publish() {
        func set<T: Equatable>(_ path: ReferenceWritableKeyPath<RaceSession, T>, _ value: T) { if self[keyPath: path] != value { self[keyPath: path] = value } }
        set(\.phase, race.phase); set(\.countdown, race.countdown); set(\.lap, race.lap)
        set(\.time, race.phase == .finished ? race.time : (race.time * 10).rounded(.down) / 10)
        set(\.position, race.position)
        set(\.speed, Int(race.player.speed * 1.8) * 2); set(\.boosting, race.player.boost > 0)
    }

    static func clock(_ t: Double, places: Int = 2) -> String {
        let scale = places == 1 ? 10 : 100, n = Int((t * Double(scale)).rounded(.down)), s = n / scale
        return "\(s / 60):" + (s % 60 < 10 ? "0" : "") + "\(s % 60)." + (places == 2 && n % scale < 10 ? "0" : "") + "\(n % scale)"
    }
}
