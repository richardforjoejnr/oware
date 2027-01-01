import Foundation
import RaceEngine

/// The ways to race. All on the same road, with the same two thumbs.
enum RaceMode: Equatable {
    case free
    /// The same rivals and light for everybody, all day. The number is the day.
    case daily(Int)
    /// Two to four people take turns on one phone. The quickest wins.
    case pass(Int)

    static func today(_ date: Date = .now, calendar: Calendar = .current) -> RaceMode {
        .daily((calendar.dateComponents([.day], from: Date(timeIntervalSince1970: 0), to: calendar.startOfDay(for: date)).day ?? 0) + 1)
    }
}

enum Light: CaseIterable { case day, evening, rain }

/// What gave the van its push.
enum Boost: Equatable { case treat(Treat.Kind), slipstream }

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
    /// What is pushing the van now.
    private(set) var boosting: Boost?
    private(set) var best: Double?
    private(set) var isNewBest = false
    private(set) var isFirstFinish = false
    /// The card waits a moment after the line, so the finish is seen.
    private(set) var showResult = false
    /// At the start of a lap: seconds ahead of the best run (or behind it, below zero).
    private(set) var split: Double?
    /// Won for the first time, so "Faster rivals" has just opened.
    private(set) var opened = false
    /// "Last lap!" is up.
    private(set) var lastLapCall = false
    /// 3, 2, 1 after a pause, so nobody is thrown back in at full speed. 0: driving.
    private(set) var resuming = 0
    /// Go up by one each time, to set off a tap in the hand.
    private(set) var boosts = 0
    private(set) var knocks = 0
    private(set) var knockStrength = 0.5
    var paused = false
    var steering = Steering()

    @ObservationIgnored private(set) var race: Race
    @ObservationIgnored private var previous: [Car]
    /// The last treat the player drove through, so it can vanish.
    @ObservationIgnored private(set) var taken: Int?
    @ObservationIgnored private var boost: Boost?
    @ObservationIgnored var onEvent: ((Race.Event) -> Void)?
    @ObservationIgnored private var owed = 0.0
    @ObservationIgnored private var sinceFinish = 0.0
    @ObservationIgnored private var hold = 0.0
    @ObservationIgnored private var callUntil = 0.0
    @ObservationIgnored private var splitUntil = 0.0
    /// The best run so far, to race against, and this one as it happens.
    @ObservationIgnored private(set) var ghost: Ghost?
    @ObservationIgnored private var run = Ghost()
    static let rollOut = 2.4, hush = 0.6
    @ObservationIgnored private var laps: Int
    @ObservationIgnored private let usualLaps: Int
    private(set) var mode = RaceMode.free
    /// The road with left and right swapped. Only the picture and the wheel change: the race underneath is
    /// the same, so times and medals count the same.
    private(set) var mirrored = false
    /// How the street looks this time. It never changes how the vans drive.
    private(set) var light = Light.day
    /// Passing the phone: everybody's time so far this round.
    private(set) var turns: [Double] = []
    private(set) var dailyBest: Double?
    @ObservationIgnored private var races = 0
    @ObservationIgnored private var seed: UInt64 = 1
    @ObservationIgnored private var roundBest: Ghost?
    @ObservationIgnored private let autopilot: Bool
    @ObservationIgnored private let keeps: Bool
    @ObservationIgnored let speedUp: Double
    @ObservationIgnored private let defaults: UserDefaults
    /// The number goes up when the road changes enough to change the times.
    private static let bestKey = "best.circleToMakola.2.3laps", ghostKey = "ghost.circleToMakola.2.3laps"
    static let wonKey = "won", quickKey = "fasterRivals", mirrorKey = "mirroredRoad"

    /// The autopilot for tests and pictures. It knows the market lane.
    private static let driver = { var d = Driver.good; d.usesLane = true; return d }()

    init(laps: Int = 3, autopilot: Bool = false, keeps: Bool = false, speedUp: Double = 1, defaults: UserDefaults = .standard) {
        self.laps = laps; usualLaps = laps; self.autopilot = autopilot; self.keeps = keeps || !autopilot; self.speedUp = speedUp; self.defaults = defaults
        race = Race(laps: laps, quick: defaults.bool(forKey: Self.quickKey), seed: autopilot ? 1 : .random(in: 1...(.max)))
        previous = race.cars
        best = Self.savedBest(defaults)
        ghost = Self.savedGhost(defaults)
    }

    static func savedBest(_ defaults: UserDefaults = .standard) -> Double? {
        let saved = defaults.double(forKey: bestKey)
        return saved > 0 ? saved : nil
    }

    private static func savedGhost(_ defaults: UserDefaults) -> Ghost? { defaults.data(forKey: ghostKey).flatMap { try? PropertyListDecoder().decode(Ghost.self, from: $0) } }

    var totalLaps: Int { laps }

    /// Whether the next ordinary race is on the mirrored road.
    static func wantsMirror(_ defaults: UserDefaults = .standard) -> Bool { defaults.bool(forKey: mirrorKey) || Flags.has("mirror") }

    /// A new race of this kind, from the menu.
    func start(_ new: RaceMode, today: Date = .now) {
        mode = new; turns = []; roundBest = nil
        mirrored = new == .free && Self.wantsMirror(defaults)
        if case .daily(let day) = new { dailyBest = defaults.integer(forKey: "daily.day") == day ? defaults.double(forKey: "daily.best") : nil }
        else { dailyBest = nil }
        restart()
    }

    /// The same kind of race again: the next turn when the phone is being passed.
    func restart() {
        if case .pass(let players) = mode, turns.count >= players { turns = []; roundBest = nil }
        switch mode {
        case .free: seed = autopilot ? 1 : .random(in: 1...(.max)); light = Flags.number("light").map { Light.allCases[min(2, max(0, Int($0)))] } ?? Light.allCases[[0, 1, 0, 2][races % 4]]; races += 1
        case .daily(let day): seed = UInt64(day); light = Light.allCases[day % 3]
        case .pass: if turns.isEmpty { seed = .random(in: 1...(.max)) }; light = .day      // the same rivals for everybody
        }
        if case .pass = mode { laps = 2; ghost = roundBest } else { laps = usualLaps; ghost = Self.savedGhost(defaults) ?? (run.isEmpty || phase != .finished || !autopilot ? nil : run) }
        race = Race(laps: laps, quick: mode == .free && defaults.bool(forKey: Self.quickKey), seed: seed)
        run = Ghost(); split = nil; splitUntil = 0; opened = false
        previous = race.cars; owed = 0; callUntil = 0; taken = nil; paused = false; isNewBest = false; isFirstFinish = false; showResult = false; lastLapCall = false; resuming = 0; hold = 0; sinceFinish = 0; steering = Steering()
        publish()
    }

    /// Leaving the app or taking a call: stop, and let go of the wheel.
    func interrupt() {
        steering = Steering()
        if phase != .finished { paused = true }
    }

    /// Carries on from a pause, after 3, 2, 1.
    func resume() {
        paused = false
        if phase == .racing { hold = 3 * Self.hush; resuming = 3 }
    }

    func advance(_ seconds: Double) {
        guard !paused, seconds.isFinite, seconds > 0 else { return }
        if hold > 0 {
            hold -= min(seconds, 0.1)
            let left = max(0, Int((hold / Self.hush).rounded(.up)))
            if left != resuming { resuming = left }
            return
        }
        if race.phase == .finished { coast(min(seconds, 0.1)); return }
        owed += min(seconds, 0.1) * speedUp      // after a hitch the race waits, it does not leap ahead
        while owed >= Race.tick, race.phase != .finished {
            owed -= Race.tick
            previous = race.cars
            for event in race.step(steer: autopilot ? Self.driver.steer(car: 0, in: race) : mirrored ? -steering.value : steering.value) { handle(event) }
            if race.phase != .countdown { run.record(race.player, step: race.ticks - Race.countdownSeconds * 60) }
        }
        publish()
    }

    private func coast(_ seconds: Double) {
        guard sinceFinish < 8 else { return }      // then the picture rests behind the card
        sinceFinish += seconds * speedUp
        owed += seconds
        while owed >= Race.tick { owed -= Race.tick; previous = race.cars; race.rollOut() }
        if !showResult, sinceFinish >= Self.rollOut { showResult = true }
    }

    /// The van one place ahead at the flag, and by how much. Nil for the winner.
    var beatenBy: (car: Int, gap: Double)? {
        guard let mine = race.player.finish else { return nil }
        return race.cars.indices.dropFirst().compactMap { i in race.cars[i].finish.flatMap { $0 < mine ? (i, mine - $0) : nil } }.min { $0.1 < $1.1 }
    }

    /// Where the best run was at this moment of it. Nil with no best run, and before and after the race.
    var ghostNow: (distance: Double, offset: Double)? { race.phase == .racing ? ghost?.place(at: race.time + owed) : nil }

    /// A van between two engine steps, so it glides on any screen.
    func shown(_ i: Int) -> (distance: Double, offset: Double, drift: Double, speed: Double, slide: Double) {
        let t = owed / Race.tick, a = previous[i], b = race.cars[i]
        func mix(_ x: Double, _ y: Double) -> Double { x + (y - x) * t }
        return (mix(a.distance, b.distance), mix(a.offset, b.offset), mix(a.drift, b.drift), mix(a.speed, b.speed), mix(a.slide, b.slide))
    }

    private func handle(_ event: Race.Event) {
        onEvent?(event)
        switch event {
        case .treat(let n): boosts += 1; taken = n; boost = .treat(race.treats[n].kind)
        case .slipstream: boosts += 1; boost = .slipstream
        case .hole: knockStrength = 0.7; knocks += 1
        case .scrape: knockStrength = 0.5; knocks += 1
        case .bump(let hard): knockStrength = 0.35 + hard * 0.65; knocks += 1
        case .finish:
            guard let t = race.player.finish else { return }
            if case .pass = mode {
                if t < turns.min() ?? .infinity { roundBest = run }
                turns.append(t); return
            }
            if case .daily(let day) = mode, t < dailyBest ?? .infinity { dailyBest = t; if keeps { defaults.set(day, forKey: "daily.day"); defaults.set(t, forKey: "daily.best") } }
            if best.map({ t < $0 }) ?? true {
                isNewBest = best != nil; isFirstFinish = best == nil
                best = t; ghost = run
                if keeps { defaults.set(t, forKey: Self.bestKey); defaults.set(try? PropertyListEncoder().encode(run), forKey: Self.ghostKey) }
            }
            if race.position == 1, !defaults.bool(forKey: Self.wonKey) { opened = true; if keeps { defaults.set(true, forKey: Self.wonKey) } }
        case .lap(let n):
            if n == laps { callUntil = race.time + 2.2 }
            if let then = ghost?.time(at: Double(n - 1) * race.track.length) { split = then - race.time; splitUntil = race.time + 3 }
        case .go: break
        }
    }

    /// Only what changed, so the overlay is not redrawn 60 times a second for nothing.
    private func publish() {
        func set<T: Equatable>(_ path: ReferenceWritableKeyPath<RaceSession, T>, _ value: T) { if self[keyPath: path] != value { self[keyPath: path] = value } }
        set(\.phase, race.phase); set(\.countdown, race.countdown); set(\.lap, race.lap)
        set(\.time, race.phase == .finished ? race.time : (race.time * 10).rounded(.down) / 10)
        set(\.position, race.position); set(\.lastLapCall, race.phase == .racing && race.time < callUntil && race.lap == laps && laps > 1)
        set(\.speed, Int(race.player.speed * 1.8) * 2); set(\.boosting, race.phase == .racing && race.player.boost > 0 ? boost : nil)
        if split != nil, race.phase != .racing || race.time > splitUntil { split = nil }
    }

    /// What a time is worth. Gold is a clean drive that finds nearly everything.
    enum Medal: String, CaseIterable {
        case gold, silver, bronze
        var under: Double { switch self { case .gold: 72; case .silver: 76; case .bronze: 83 } }
        static func earned(_ time: Double) -> Medal? { allCases.first { time < $0.under } }
        /// The one to go for next, given the best so far.
        static func next(after best: Double?) -> Medal? { allCases.last { (best ?? .infinity) >= $0.under } }
    }

    static func clock(_ t: Double, places: Int = 2) -> String {
        let scale = places == 1 ? 10 : 100, n = Int((t * Double(scale)).rounded(.down)), s = n / scale
        return "\(s / 60):" + (s % 60 < 10 ? "0" : "") + "\(s % 60)." + (places == 2 && n % scale < 10 ? "0" : "") + "\(n % scale)"
    }
}
