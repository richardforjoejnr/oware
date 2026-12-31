import Foundation

/// How the van drives. Every number that decides whether it is fun is here.
public struct Handling: Sendable {
    /// The van drives itself up to this, in metres a second (90 km/h).
    public var cruise = 25.0
    public var acceleration = 9.0
    /// Sideways speed at full steering, and how quickly the van answers.
    public var steering = 9.0
    public var response = 7.0
    /// How much a bend pushes the van to its outside.
    public var pull = 0.24
    /// Seconds of steering into a bend that fill the boost, then what it gives.
    public var chargeTime = 1.0
    public var boostSpeed = 6.0
    public var boostTime = 1.3
    /// Rubbing the barrier: slower for a moment, never stopped.
    public var scrapeSpeed = 17.0
    public var scrapeTime = 0.4
    /// From the van's middle to the barrier it touches.
    public var halfWidth = 1.1
    public init() {}
}

/// One van. `distance` counts from the start line and keeps growing lap after lap, and a van can only
/// go forwards, so there is no wrong way and no lap to steal.
public struct Car: Equatable, Sendable {
    public internal(set) var distance: Double
    public internal(set) var offset: Double
    public internal(set) var speed = 0.0
    /// Sideways speed, to the right.
    public internal(set) var drift = 0.0
    /// 0 to 1. Full, it becomes a boost when the van comes out of the bend.
    public internal(set) var charge = 0.0
    public internal(set) var boost = 0.0
    public internal(set) var scrape = 0.0
}

/// A race in fixed steps of 1/60 s. The same inputs always give the same race.
public struct Race: Sendable {
    public enum Phase: Equatable, Sendable { case countdown, racing, finished }
    public enum Event: Equatable, Sendable { case go, lap(Int), boost, scrape, finish }

    public static let tick = 1.0 / 60
    public static let countdownSeconds = 3
    /// A bend counts as one below this radius, in metres.
    static let bendRadius = 170.0

    public let track: Track
    public let handling: Handling
    public let laps: Int
    public private(set) var phase = Phase.countdown
    public private(set) var car: Car
    public private(set) var ticks = 0
    /// Race time, exact to the moment the line was crossed.
    public private(set) var finishTime: Double?

    public init(track: Track = .circleToMakola, laps: Int = 2, handling: Handling = Handling()) {
        precondition(laps > 0)
        self.track = track; self.laps = laps; self.handling = handling
        car = Car(distance: -8, offset: 2)
    }

    /// 3, 2, 1 while counting down, then 0.
    public var countdown: Int { max(0, Self.countdownSeconds - ticks / 60) }
    /// Seconds since "go".
    public var time: Double { finishTime ?? max(0, Double(ticks - Self.countdownSeconds * 60) * Self.tick) }
    /// 1 on the first lap.
    public var lap: Int { min(laps, max(0, Int((car.distance / track.length).rounded(.down))) + 1) }

    /// One step. `steer` runs from -1 (left) to 1 (right).
    @discardableResult
    public mutating func step(steer input: Double) -> [Event] {
        guard phase != .finished else { return [] }
        ticks += 1
        if phase == .countdown {
            guard ticks >= Self.countdownSeconds * 60 else { return [] }
            phase = .racing
            return [.go]
        }
        let steer = input.isFinite ? min(1, max(-1, input)) : 0
        let dt = Self.tick, h = handling
        var events: [Event] = []
        let bend = track.place(at: car.distance).curvature

        // Sideways: the wheel, less the push of the bend.
        car.drift += (steer * h.steering - car.drift) * min(1, h.response * dt)
        car.offset += (car.drift - bend * car.speed * car.speed * h.pull) * dt
        let edge = track.width / 2 - h.halfWidth
        if abs(car.offset) > edge {
            car.offset = car.offset > 0 ? edge : -edge
            car.drift = 0
            if car.scrape == 0 { events.append(.scrape) }
            car.scrape = h.scrapeTime
        } else {
            car.scrape = max(0, car.scrape - dt)
        }

        // Steering into a bend fills the boost; coming out of it, or letting go, spends it.
        let inBend = abs(bend) > 1 / Self.bendRadius
        if inBend && steer * bend > 0 && car.scrape == 0 {
            car.charge = min(1, car.charge + dt / h.chargeTime)
        } else if car.charge >= 1 {
            car.charge = 0; car.boost = h.boostTime
            events.append(.boost)
        } else {
            car.charge = max(0, car.charge - dt * 0.5)
        }

        let top = car.scrape > 0 ? h.scrapeSpeed : h.cruise + (car.boost > 0 ? h.boostSpeed : 0)
        let change = car.speed < top ? h.acceleration * (car.boost > 0 ? 2 : 1) : -h.acceleration * 2.5
        car.speed = change > 0 ? min(top, car.speed + change * dt) : max(top, car.speed + change * dt)
        car.boost = max(0, car.boost - dt)

        // Along: the inside of a bend is shorter, so a tight line is a real saving.
        let before = car.distance, lapBefore = lap
        car.distance += car.speed * dt / max(0.5, 1 - bend * car.offset)
        let line = Double(laps) * track.length
        if car.distance >= line {
            let part = (line - before) / (car.distance - before)
            finishTime = (Double(ticks - 1 - Self.countdownSeconds * 60) + part) * dt
            phase = .finished
            events.append(.finish)
        } else if lap > lapBefore {
            events.append(.lap(lap))
        }
        return events
    }

    mutating func placeForTesting(distance: Double, offset: Double, speed: Double) {
        car.distance = distance; car.offset = offset; car.speed = speed; car.drift = 0; car.charge = 0
    }
}

/// Drives by the simplest good rule: head for the inside of the bend ahead. For tests, screenshots,
/// and as the start of the rivals.
public enum Autopilot {
    public static func steer(_ race: Race) -> Double {
        let ahead = race.track.place(at: race.car.distance + 18).curvature
        let target = abs(ahead) > 0.004 ? (ahead > 0 ? 4.0 : -4.0) : 0
        return min(1, max(-1, (target - race.car.offset) * 0.7 + ahead * 40))
    }
}
