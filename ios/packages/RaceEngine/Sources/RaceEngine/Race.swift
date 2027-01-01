import Foundation

/// How the vans drive. Every number that decides whether it is fun is here.
public struct Handling: Sendable {
    /// A van drives itself up to this, in metres a second (about 120 km/h).
    public var cruise = 34.0
    public var acceleration = 15.0
    /// Sideways speed at full steering, and how quickly the van answers.
    public var steering = 13.0
    public var response = 14.0
    /// How much a bend pushes a van to its outside.
    public var pull = 0.12
    /// Driving through water: this much faster, at once, for this long.
    public var boostSpeed = 13.0
    public var boostTime = 1.5
    /// How near the middle of a sachet counts as driving through it.
    public var reach = 2.0
    /// Rubbing the barrier: slower for a moment, never stopped.
    public var scrapeSpeed = 25.0
    public var scrapeTime = 0.35
    public var halfWidth = 1.25, vanLength = 4.7, vanWidth = 2.45
    public init() {}
}

/// Cold water on the road. Every van can take every one, every lap.
public struct Water: Equatable, Sendable {
    public let distance, offset: Double
}

/// One van. `distance` counts from the start line and keeps growing lap after lap, and a van can only
/// go forwards, so there is no wrong way and no lap to steal.
public struct Car: Equatable, Sendable {
    public internal(set) var distance: Double
    public internal(set) var offset: Double
    public internal(set) var speed = 0.0
    /// Sideways speed, to the right.
    public internal(set) var drift = 0.0
    public internal(set) var boost = 0.0
    public internal(set) var scrape = 0.0
    /// How much the tyres are sliding, -1 to 1, positive with the nose to the right. For smoke, marks and
    /// sound only: it never costs speed.
    public internal(set) var slide = 0.0
    /// Race time when it crossed the line, exact to the moment.
    public internal(set) var finish: Double?
}

/// A race in fixed steps of 1/60 s between the player (car 0) and three rivals. The same seed and
/// inputs always give the same race.
public struct Race: Sendable {
    public enum Phase: Equatable, Sendable { case countdown, racing, finished }
    /// What happened to the player. A bump says how hard, 0 to 1.
    public enum Event: Equatable, Sendable { case go, lap(Int), water(Int), scrape, bump(Double), finish }

    public static let tick = 1.0 / 60
    public static let countdownSeconds = 3
    /// Vans leaning on each other knock once, not thirty times a race.
    static let bumpPause = 30

    public let track: Track
    public let handling: Handling
    public let laps: Int
    public let water: [Water]
    public private(set) var phase = Phase.countdown
    public private(set) var cars: [Car]
    public private(set) var ticks = 0
    private let rivals: [Driver]
    private var touching = false, lastBump = -1000

    public var player: Car { cars[0] }

    public init(track: Track = .circleToMakola, laps: Int = 3, rivals count: Int = 3, seed: UInt64 = 1, handling: Handling = Handling()) {
        precondition(laps > 0 && (0...3).contains(count))
        self.track = track; self.laps = laps; self.handling = handling
        water = Self.water(on: track)
        // The player starts at the back, with everyone to chase.
        cars = Array([Car(distance: -18, offset: 2.6), Car(distance: -9, offset: 2.6), Car(distance: -9, offset: -2.6), Car(distance: -17, offset: -2.6)].prefix(count + 1))
        var random = SplitMix64(state: seed)
        rivals = Driver.rivals.prefix(count).map { d in
            var d = d; d.pace += (random.unit() - 0.5) * 0.04; d.mood = UInt64(random.unit() * 1e9); return d
        }
    }

    /// One roughly every three seconds, crossing from side to side so there is always a reason to steer.
    static func water(on track: Track) -> [Water] {
        let sides = [-3.6, 3.2, 0, 3.8, -3.2, 2.4, -4.0, 3.6, -1.2]
        let gap = track.length / Double(sides.count)
        return sides.enumerated().map { Water(distance: 75 + Double($0) * gap, offset: $1) }
    }

    /// 3, 2, 1 while counting down, then 0.
    public var countdown: Int { max(0, Self.countdownSeconds - ticks / 60) }
    /// Seconds since "go".
    public var time: Double { player.finish ?? max(0, Double(ticks - Self.countdownSeconds * 60) * Self.tick) }
    /// 1 on the first lap.
    public var lap: Int { min(laps, max(0, Int((player.distance / track.length).rounded(.down))) + 1) }
    /// 1 for the leader. Finished vans rank by time, the rest by how far they have got.
    public var position: Int {
        1 + cars.dropFirst().count { rival in
            switch (rival.finish, player.finish) {
            case let (r?, p?): r < p
            case (_?, nil): true
            case (nil, _?): false
            case (nil, nil): rival.distance > player.distance
            }
        }
    }

    /// One step. `steer` runs from -1 (left) to 1 (right).
    @discardableResult
    public mutating func step(steer input: Double) -> [Event] {
        guard phase != .finished else { return [] }
        ticks += 1
        let steer = input.isFinite ? min(1, max(-1, input)) : 0
        if phase == .countdown {
            // The wheels answer already, so a thumb held before "go" counts from the first moment.
            cars[0].drift += (steer * handling.steering - cars[0].drift) * min(1, handling.response * Self.tick)
            guard ticks >= Self.countdownSeconds * 60 else { return [] }
            phase = .racing
            return [.go]
        }
        var events: [Event] = []
        let lapBefore = lap, wheels = [steer] + rivals.indices.map { rivals[$0].steer(car: $0 + 1, in: self) }
        for i in cars.indices {
            // Rivals ease off when well ahead of the player and push on when behind, so there is nearly
            // always somebody to race. They still drive every metre: nobody jumps forward.
            let gap = i == 0 ? 0 : cars[i].distance - player.distance
            // Without water a rival never goes much faster than the player can: what wins is on the road.
            let pace = i == 0 ? 1 : min(Driver.topPace, rivals[i - 1].pace - min(0.18, max(-0.18, gap / 260)))
            let happened = move(i, steer: wheels[i], pace: pace)
            if i == 0 { events += happened }
        }
        let bumped = separate()
        if let bumped, !touching, ticks - lastBump >= Self.bumpPause { events.append(.bump(bumped)); lastBump = ticks }
        touching = bumped != nil
        if player.finish != nil { phase = .finished; events.append(.finish) }
        else if lap > lapBefore { events.append(.lap(lap)) }
        return events
    }

    /// After the flag: everyone rolls on over the line, for the finish to be seen. The player's van drives
    /// itself and eases off. Places and the player's time are settled and do not change.
    public mutating func rollOut() {
        guard phase == .finished else { return }
        ticks += 1
        let wheels = [Driver.good.steer(car: 0, in: self)] + rivals.indices.map { rivals[$0].steer(car: $0 + 1, in: self) }
        for i in cars.indices { _ = move(i, steer: wheels[i], pace: cars[i].finish == nil ? rivals[max(0, i - 1)].pace : 0.55) }
        cars[0].boost = 0
        _ = separate()
    }

    private mutating func move(_ i: Int, steer: Double, pace: Double) -> [Event] {
        let dt = Self.tick, h = handling
        var car = cars[i], events: [Event] = []
        let bend = track.place(at: car.distance).curvature

        // Sideways: the wheel, less the push of the bend. A van just pulling away turns more gently.
        car.drift += (steer * h.steering - car.drift) * min(1, h.response * dt)
        car.offset += (car.drift * min(1, 0.4 + car.speed / 20) - bend * car.speed * car.speed * h.pull) * dt
        // Tyres slide on a hard bend, more when steering into it, and spin for a moment at the start.
        let load = bend * car.speed * car.speed, into = bend * steer > 0 ? 1.0 : 0.45
        let corner = min(1, max(0, (abs(load) - 11) / 14)) * into * (load < 0 ? -1 : 1)
        let launch = car.speed < 15 ? 0.6 * (steer < 0 ? -1 : 1) : 0
        car.slide += ((abs(corner) > abs(launch) ? corner : launch) - car.slide) * min(1, 7 * dt)
        let edge = track.width / 2 - h.halfWidth
        if abs(car.offset) > edge {
            car.offset = car.offset > 0 ? edge : -edge
            if car.scrape == 0 { events.append(.scrape) }
            car.scrape = h.scrapeTime
        } else {
            car.scrape = max(0, car.scrape - dt)
        }

        let top = car.boost > 0 ? h.cruise * min(1, pace + 0.05) + h.boostSpeed : (car.scrape > 0 ? h.scrapeSpeed : h.cruise * pace)
        if car.speed < top { car.speed = min(top, car.speed + h.acceleration * dt) }
        else { car.speed = max(top, car.speed - h.acceleration * 1.2 * dt) }
        car.boost = max(0, car.boost - dt)

        // Along: the inside of a bend is shorter, so a tight line is a real saving.
        let before = car.distance
        car.distance += car.speed * dt / max(0.5, 1 - bend * car.offset)
        if let n = waterCrossed(from: before, to: car.distance), abs(water[n].offset - car.offset) < h.reach {
            car.boost = h.boostTime
            car.speed = max(car.speed, h.cruise + h.boostSpeed * 0.6)      // a kick you feel, not a slow build
            events.append(.water(n))
        }
        let line = Double(laps) * track.length
        if car.finish == nil, car.distance >= line {
            let part = (line - before) / (car.distance - before)
            car.finish = (Double(ticks - 1 - Self.countdownSeconds * 60) + part) * dt
        }
        cars[i] = car
        return events
    }

    private func waterCrossed(from a: Double, to b: Double) -> Int? {
        water.indices.first { n in
            let lap = ((b - water[n].distance) / track.length).rounded(.down)
            let at = lap * track.length + water[n].distance
            return at > a && at <= b && at > 0
        }
    }

    /// Vans side by side are solid. Nose to tail they ease apart sideways, and the one behind cannot drive through the one in front.
    /// How hard the player touched somebody, if they did.
    private mutating func separate() -> Double? {
        let h = handling, edge = track.width / 2 - h.halfWidth
        var bumped: Double?
        for i in cars.indices { for j in cars.indices where j > i {
            let along = cars[i].distance - cars[j].distance, across = cars[i].offset - cars[j].offset
            guard abs(along) < h.vanLength, abs(across) < h.vanWidth else { continue }
            let side = across >= 0 ? 1.0 : -1, overlap = h.vanWidth - abs(across), noseToTail = abs(along) > h.vanLength * 0.55
            if i == 0 { bumped = max(bumped ?? 0, min(1, abs(noseToTail ? cars[i].speed - cars[j].speed : cars[i].drift - cars[j].drift) / 13)) }
            let push = noseToTail ? overlap * 0.12 : min(0.3, overlap / 2)
            func clamp(_ x: Double) -> Double { min(edge, max(-edge, x)) }
            cars[i].offset = clamp(cars[i].offset + side * push)
            cars[j].offset = clamp(cars[j].offset - side * push)
            if !noseToTail {      // against the barrier only one of them can give way
                let left = min(0.3, h.vanWidth - (cars[i].offset - cars[j].offset) * side)
                if left > 0.001 { if abs(cars[i].offset) >= edge { cars[j].offset = clamp(cars[j].offset - side * left) } else if abs(cars[j].offset) >= edge { cars[i].offset = clamp(cars[i].offset + side * left) } }
            }
            if noseToTail {
                let (back, front) = along < 0 ? (i, j) : (j, i)
                // Water is never wasted: a van on a boost shoulders past instead of being held up.
                guard cars[back].boost == 0 else { continue }
                cars[back].speed = min(cars[back].speed, max(cars[front].speed - 0.5, h.cruise * 0.6))
            }
        } }
        return bumped
    }

    mutating func placeForTesting(_ i: Int = 0, distance: Double, offset: Double, speed: Double) {
        cars[i].distance = distance; cars[i].offset = offset; cars[i].speed = speed; cars[i].drift = 0; cars[i].boost = 0; cars[i].slide = 0
    }
}

/// Somebody at the wheel: a rival, or the autopilot that tests and screenshots use.
public struct Driver: Sendable {
    /// Of the cruising speed.
    public var pace: Double
    /// How far to the inside of a bend, in metres, and where on a straight.
    public var inside: Double, straight: Double
    /// How far ahead water catches the eye. 0: never goes for it.
    public var thirst: Double
    /// How much of the water it bothers with, 0 to 1, and which: the mood changes every race.
    public var appetite = 1.0
    /// Moves across to sit in front of the player, now and then. Never on a boost, so it can be passed.
    public var blocks = false
    var mood: UInt64 = 0

    /// The most a rival reaches without water, of the cruising speed.
    static let topPace = 1.03

    static let rivals = [
        Driver(pace: 1.000, inside: 4.4, straight: 1.5, thirst: 40, appetite: 0.45),                  // 7 hugs the inside
        Driver(pace: 0.945, inside: 1.0, straight: -2.5, thirst: 60, appetite: 0.74),                 // 41 goes for the water
        Driver(pace: 0.990, inside: 2.8, straight: -0.5, thirst: 35, appetite: 0.60, blocks: true),   // 58 gets in the way
    ]
    /// Someone who has played a few times.
    public static let good = Driver(pace: 1, inside: 3.5, straight: 0, thirst: 55)

    public func steer(car i: Int, in race: Race) -> Double {
        let car = race.cars[i], h = race.handling, bend = race.track.place(at: car.distance).curvature
        let ahead = race.track.place(at: car.distance + 20).curvature
        var target = abs(ahead) > 0.004 ? (ahead > 0 ? inside : -inside) : straight
        let here = race.track.wrap(car.distance)
        if let n = race.water.firstIndex(where: { race.track.wrap($0.distance - here) < thirst }) {
            let lap = UInt64(max(0, (car.distance + thirst) / race.track.length))
            var choice = SplitMix64(state: mood &+ UInt64(n) &* 7_919 &+ lap &* 104_729)
            if choice.unit() < appetite { target = race.water[n].offset }
            else if abs(target - race.water[n].offset) < 2.6 { target = race.water[n].offset + (race.water[n].offset > 0 ? -2.8 : 2.8) }
        }
        let behind = car.distance - race.player.distance
        if blocks, i > 0, behind > 6, behind < 22, race.player.boost == 0, UInt64(car.distance / 120) % 2 == mood % 2 { target = min(4.5, max(-4.5, race.player.offset)) }
        // Go round a slower van in front, on the side with more room.
        for (j, other) in race.cars.enumerated() where j != i {
            let gap = other.distance - car.distance
            if gap > 0, gap < 13, abs(other.offset - target) < 2.4, other.speed < car.speed + 1 { target = other.offset + (other.offset > 0 ? -2.9 : 2.9) }
        }
        return min(1, max(-1, (target - car.offset) * 0.45 + bend * car.speed * car.speed * h.pull / h.steering))
    }
}

/// Small, fast and repeatable (the same generator as Lelu Oware's).
struct SplitMix64 {
    var state: UInt64
    mutating func unit() -> Double {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return Double((z ^ (z >> 31)) >> 11) / Double(1 << 53)
    }
}
