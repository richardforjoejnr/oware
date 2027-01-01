import Foundation

/// How the vans drive. Every number that decides whether it is fun is here.
public struct Handling: Sendable {
    /// A van drives itself up to this, in metres a second (about 120 km/h).
    public var cruise = 34.0
    public var acceleration = 15.0
    /// Sideways speed at full steering, and how quickly the van answers. Thumbs are all or nothing, so a
    /// quicker van than this is thrown from barrier to barrier.
    public var steering = 10.0
    public var response = 14.0
    /// How much a bend pushes a van to its outside.
    public var pull = 0.12
    /// How near the middle of a treat counts as driving through it.
    public var reach = 2.0
    /// Rubbing the barrier: slower for a moment, never stopped.
    public var scrapeSpeed = 25.0
    public var scrapeTime = 0.35
    /// Running into something solid, and a hole in the road.
    public var knockSpeed = 14.0, knockTime = 0.3
    public var holeSpeed = 27.0, holeTime = 0.3
    /// Slipstream: how far behind another van its wake reaches, how far to the side,
    /// how fast a van must be going, how many seconds in it earn a push, and what the push is.
    public var wakeLength = 18.0, wakeWidth = 1.5, wakeSpeed = 20.0
    public var wakeTime = 0.7
    public var wakePush = 12.0, wakePushTime = 1.3
    public var halfWidth = 1.25, vanLength = 4.7, vanWidth = 2.45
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
    /// Seconds of a treat left, and what it adds to the speed.
    public internal(set) var boost = 0.0
    public internal(set) var push = 0.0
    /// How much of a slipstream has been gathered, 0 to 1. At 1 it turns into a push.
    public internal(set) var tow = 0.0
    public internal(set) var scrape = 0.0
    /// Slowed for a moment by a hole or a knock, to this speed.
    public internal(set) var slow = 0.0
    public internal(set) var slowTo = 0.0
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
    public enum Event: Equatable, Sendable { case go, lap(Int), treat(Int), slipstream, scrape, hole, bump(Double), finish }

    public static let tick = 1.0 / 60
    public static let countdownSeconds = 3
    /// Vans leaning on each other knock once, not thirty times a race.
    static let bumpPause = 30

    public let track: Track
    public let handling: Handling
    public let laps: Int
    public let street: Street
    /// "Faster rivals".
    public let quick: Bool
    public var treats: [Treat] { street.treats }
    public private(set) var phase = Phase.countdown
    public private(set) var cars: [Car]
    public private(set) var ticks = 0
    private let rivals: [Driver]
    private var touching = false, lastBump = -1000, lastCrash = -1000

    public var player: Car { cars[0] }

    public init(track: Track = .circleToMakola, laps: Int = 3, street: Street = .circleToMakola, rivals count: Int = 3, quick: Bool = false, seed: UInt64 = 1, handling: Handling = Handling()) {
        precondition(laps > 0 && (0...3).contains(count))
        self.track = track; self.laps = laps; self.handling = handling
        self.street = street; self.quick = quick
        // The player starts at the back, with everyone to chase.
        cars = Array([Car(distance: -18, offset: 2.6), Car(distance: -9, offset: 2.6), Car(distance: -9, offset: -2.6), Car(distance: -17, offset: -2.6)].prefix(count + 1))
        var random = SplitMix64(state: seed)
        rivals = Driver.rivals.prefix(count).map { d in
            var d = d; d.pace += (random.unit() - 0.5) * 0.04; if quick { d.pace += Driver.quickPace; d.top += Driver.quickPace; d.appetite = min(1, d.appetite + Driver.quickAppetite) }; d.mood = UInt64(random.unit() * 1e9); return d
        }
    }

    /// The market lane opens when the leader starts the second lap.
    public var laneOpen: Bool { cars.contains { $0.distance >= track.length } }

    /// Everything solid on the road. On the first lap the tro-tro is already loading; after that it drives
    /// ahead of the player and pulls in, always the same way.
    public var blocks: [Block] { street.standing + [pullingIn] }
    /// 0 still driving, 1 standing at the stop.
    public var pulledIn: Double {
        guard player.distance >= track.length / 2 else { return 1 }
        let gap = track.wrap(street.stop.distance - player.distance + 60) - 60      // ahead of the player; behind for 60 m
        return min(1, max(0, (150 - gap) / 105))
    }
    private var pullingIn: Block {
        let p = pulledIn, smooth = p * p * (3 - 2 * p), over = max(0, (p - 0.35) / 0.65), across = over * over * (3 - 2 * over)
        return Block(kind: .trotro, distance: street.stop.distance - street.stop.run * (1 - smooth), offset: 1.4 + (street.stop.offset - 1.4) * across)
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
            let pace = i == 0 ? 1 : min(rivals[i - 1].top, rivals[i - 1].pace - min(0.18, max(-0.18, gap / 260)))
            let happened = move(i, steer: wheels[i], pace: pace)
            if i == 0 { events += happened }
        }
        let towed = cars.indices.map { gather($0) }
        if towed[0] { events.append(.slipstream) }
        if let hard = standing() { if ticks - lastCrash >= Self.bumpPause { events.append(.bump(hard)) }; lastCrash = ticks }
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
        for i in cars.indices { cars[i].tow = 0 }
        cars[0].boost = 0
        _ = standing(); _ = separate()
    }

    private mutating func move(_ i: Int, steer: Double, pace: Double) -> [Event] {
        let dt = Self.tick, h = handling, open = laneOpen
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
        let limits = bounds(car, open: open)
        if !limits.contains(car.offset) {
            // The end of a stall gives a van time to slide to one side; a barrier does not give at all.
            let to = min(limits.upperBound, max(limits.lowerBound, car.offset)), give = abs(to - car.offset)
            car.offset = give > 0.5 ? car.offset + (to > car.offset ? 0.45 : -0.45) : to
            if car.scrape == 0 { events.append(.scrape) }
            car.scrape = h.scrapeTime
        } else {
            car.scrape = max(0, car.scrape - dt)
        }

        // A treat is never wasted: on one, a hole only shakes the van. Something solid always costs speed.
        let knocked = car.slow > 0 && (car.boost == 0 || car.slowTo < h.holeSpeed)
        let top = knocked ? car.slowTo : car.boost > 0 ? h.cruise * min(1, pace + 0.05) + car.push : (car.scrape > 0 ? h.scrapeSpeed : h.cruise * pace)
        if car.speed < top { car.speed = min(top, car.speed + h.acceleration * dt) }
        else { car.speed = max(top, car.speed - h.acceleration * 1.2 * dt) }
        car.boost = max(0, car.boost - dt); car.slow = max(0, car.slow - dt)
        if car.boost == 0 { car.push = 0 }

        // Along: the inside of a bend is shorter, so a tight line is a real saving.
        let before = car.distance
        car.distance += car.speed * dt / max(0.5, 1 - bend * car.offset)
        if let n = crossed(street.treats.map(\.distance), from: before, to: car.distance), !street.treats[n].inLane || open, abs(street.treats[n].offset - car.offset) < h.reach {
            let kind = street.treats[n].kind
            car.boost = max(car.boost, kind.time); car.push = max(car.push, kind.push)      // one on top of another keeps the best of both
            car.speed = max(car.speed, h.cruise + kind.push * 0.6); car.slow = 0             // a kick you feel, not a slow build
            events.append(.treat(n))
        }
        if let n = crossed(street.holes.map(\.distance), from: before, to: car.distance), abs(street.holes[n].offset - car.offset) < Hole.reach {
            if car.slow == 0 || car.slowTo > h.holeSpeed { car.slow = h.holeTime; car.slowTo = h.holeSpeed }
            events.append(.hole)
        }
        let line = Double(laps) * track.length
        if car.finish == nil, car.distance >= line {
            let part = (line - before) / (car.distance - before)
            car.finish = (Double(ticks - 1 - Self.countdownSeconds * 60) + part) * dt
        }
        cars[i] = car
        return events
    }

    /// The van whose wake this one is in: the nearest just ahead, in line and at speed.
    public func leading(_ i: Int) -> Int? {
        let car = cars[i], h = handling
        guard car.speed >= h.wakeSpeed else { return nil }
        return cars.indices.filter { j in
            let gap = cars[j].distance - car.distance
            return j != i && gap > 0 && gap < h.wakeLength && abs(cars[j].offset - car.offset) < h.wakeWidth && cars[j].speed >= h.wakeSpeed
        }.min { cars[$0].distance < cars[$1].distance }
    }

    /// Slipstream, the same for every van. A wobble out of the wake loses a little, not everything, and a
    /// van already on a push waits until it is over, so no push is ever wasted. True when the push comes.
    private mutating func gather(_ i: Int) -> Bool {
        let h = handling
        guard cars[i].boost == 0, leading(i) != nil else { cars[i].tow = max(0, cars[i].tow - Self.tick * 2); return false }
        cars[i].tow += Self.tick / h.wakeTime
        guard cars[i].tow >= 1 else { return false }
        cars[i].tow = 0; cars[i].boost = h.wakePushTime; cars[i].push = h.wakePush; cars[i].slow = 0
        cars[i].speed = max(cars[i].speed, h.cruise + h.wakePush * 0.6)
        return true
    }

    private func crossed(_ places: [Double], from a: Double, to b: Double) -> Int? {
        places.indices.first { n in
            let at = ((b - places[n]) / track.length).rounded(.down) * track.length + places[n]
            return at > a && at <= b && at > 0
        }
    }

    private func bounds(_ car: Car, open: Bool) -> ClosedRange<Double> {
        street.bounds(at: track.wrap(car.distance), offset: car.offset, open: open && car.distance > 0, edge: track.width / 2 - handling.halfWidth, half: handling.halfWidth)
    }

    /// The lorry, the cart and the tro-tro at its stop do not move over: whoever drives into one is turned
    /// aside and slowed, and is past it in a moment. Says how hard the player hit one, if they did.
    private mutating func standing() -> Double? {
        let h = handling, open = laneOpen
        var hit: Double?
        for block in blocks { for i in cars.indices {
            let along = track.wrap(cars[i].distance - block.distance + track.length / 2) - track.length / 2, across = cars[i].offset - block.offset
            let room = h.vanWidth / 2 + block.halfWidth
            guard cars[i].distance > 0, abs(along) < h.vanLength / 2 + block.halfLength, abs(across) < room else { continue }
            // Towards the middle of the road, unless already further out than that.
            let side = abs(across) > room * 0.5 ? (across > 0 ? 1.0 : -1) : (block.offset > 0 ? -1.0 : 1)
            let limits = bounds(cars[i], open: open), want = block.offset + side * room
            let to = limits.contains(want) ? want : block.offset - side * room
            let front = along < 0 && room - abs(across) > 0.35
            if i == 0 { hit = front ? min(1, 0.5 + cars[i].speed / 90) : 0.25 }
            cars[i].offset += min(0.4, max(-0.4, to - cars[i].offset))
            if front { cars[i].slow = h.knockTime; cars[i].slowTo = h.knockSpeed; cars[i].speed = min(cars[i].speed, h.knockSpeed + 6) }
        } }
        return hit
    }

    /// Vans side by side are solid. Nose to tail they ease apart sideways, and the one behind cannot drive through the one in front.
    /// How hard the player touched somebody, if they did.
    private mutating func separate() -> Double? {
        let h = handling, open = laneOpen
        var bumped: Double?
        for i in cars.indices { for j in cars.indices where j > i {
            let along = cars[i].distance - cars[j].distance, across = cars[i].offset - cars[j].offset
            guard abs(along) < h.vanLength, abs(across) < h.vanWidth else { continue }
            let side = across >= 0 ? 1.0 : -1, overlap = h.vanWidth - abs(across), noseToTail = abs(along) > h.vanLength * 0.55
            if i == 0 { bumped = max(bumped ?? 0, min(1, abs(noseToTail ? cars[i].speed - cars[j].speed : cars[i].drift - cars[j].drift) / 13)) }
            let push = noseToTail ? overlap * 0.12 : min(0.3, overlap / 2)
            let limits = (bounds(cars[i], open: open), bounds(cars[j], open: open))
            func clampI(_ x: Double) -> Double { min(limits.0.upperBound, max(limits.0.lowerBound, x)) }
            func clampJ(_ x: Double) -> Double { min(limits.1.upperBound, max(limits.1.lowerBound, x)) }
            func walled(_ x: Double, _ l: ClosedRange<Double>) -> Bool { x >= l.upperBound || x <= l.lowerBound }
            cars[i].offset = clampI(cars[i].offset + side * push)
            cars[j].offset = clampJ(cars[j].offset - side * push)
            if !noseToTail {      // against the barrier only one of them can give way
                let left = min(0.3, h.vanWidth - (cars[i].offset - cars[j].offset) * side)
                if left > 0.001 { if walled(cars[i].offset, limits.0) { cars[j].offset = clampJ(cars[j].offset - side * left) } else if walled(cars[j].offset, limits.1) { cars[i].offset = clampI(cars[i].offset + side * left) } }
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

    mutating func moveForTesting(distance: Double, offset: Double) { cars[0].distance = distance; cars[0].offset = offset }
    /// Puts a van somewhere and leaves its boost and slipstream as they are.
    mutating func placeSideForTesting(_ i: Int, distance: Double, offset: Double, speed: Double) {
        cars[i].distance = distance; cars[i].offset = offset; cars[i].speed = speed; cars[i].drift = 0
    }
    mutating func placeForTesting(_ i: Int = 0, distance: Double, offset: Double, speed: Double) {
        cars[i].distance = distance; cars[i].offset = offset; cars[i].speed = speed; cars[i].drift = 0; cars[i].boost = 0; cars[i].push = 0; cars[i].slow = 0; cars[i].slide = 0; cars[i].tow = 0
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
    /// Knows the market lane, and takes it when it is open.
    public var usesLane = false
    var mood: UInt64 = 0
    /// The most it reaches without a treat, of the cruising speed.
    var top = Driver.topPace

    static let topPace = 1.03
    /// What "Faster rivals" adds: a step up that somebody who has just won once can still beat.
    static let quickPace = 0.01, quickAppetite = 0.08
    /// How far behind the player a rival starts to chase, and how much further until it chases flat out.
    static let chaseFrom = 8.0, chaseOver = 30.0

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
        // A rival the player has left behind goes for more of what lies on the road, like anyone chasing.
        let chase = i == 0 ? 0 : min(1, max(0, (race.player.distance - car.distance - Self.chaseFrom) / Self.chaseOver))
        let thirst = thirst + (Self.good.thirst - thirst) * chase, appetite = appetite + (1 - appetite) * chase
        if let n = race.treats.firstIndex(where: { !$0.inLane && race.track.wrap($0.distance - here) < thirst }) {
            let lap = UInt64(max(0, (car.distance + thirst) / race.track.length))
            var choice = SplitMix64(state: mood &+ UInt64(n) &* 7_919 &+ lap &* 104_729)
            if choice.unit() < appetite { target = race.treats[n].offset }
            else if abs(target - race.treats[n].offset) < 2.6 { target = race.treats[n].offset + (race.treats[n].offset > 0 ? -2.8 : 2.8) }
        }
        let behind = car.distance - race.player.distance
        if blocks, i > 0, behind > 6, behind < 22, race.player.boost == 0, UInt64(car.distance / 120) % 2 == mood % 2 { target = min(4.5, max(-4.5, race.player.offset)) }
        // Go round a slower van in front, on the side with more room.
        for (j, other) in race.cars.enumerated() where j != i {
            let gap = other.distance - car.distance
            if gap > 0, gap < 13, abs(other.offset - target) < 2.4, other.speed < car.speed + 1 { target = other.offset + (other.offset > 0 ? -2.9 : 2.9) }
        }
        let lane = race.street.lane, inMarket = (usesLane || chase > 0.5) && race.laneOpen && here > lane.from - 50 && here < lane.to - lane.exit
        if inMarket { target = here < lane.from ? race.track.width / 2 - h.halfWidth : lane.middle }
        else if here > lane.to - lane.exit, here < lane.to, car.offset > target { target = min(target, 3) }
        for hole in race.street.holes where abs(target - hole.offset) < 1.7 {
            let gap = race.track.wrap(hole.distance - here)
            if gap < 24 { target = hole.offset + (target > hole.offset ? 1.9 : -1.9) }
        }
        for block in race.blocks where !inMarket {
            let gap = race.track.wrap(block.distance - here + 8) - 8, room = h.vanWidth / 2 + block.halfWidth + 0.35
            if car.distance > 0, gap < 48, abs(target - block.offset) < room { target = block.offset + (block.offset > 0 ? -room : room) }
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
