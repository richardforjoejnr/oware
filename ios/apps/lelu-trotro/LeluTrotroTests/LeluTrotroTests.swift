import RaceEngine
import RealityKit
import XCTest
@testable import LeluTrotro

@MainActor final class WorldTests: XCTestCase {
    func testTheStreetIsAsBusyAsPlannedInFewDrawCalls() {
        let city = City(track: .circleToMakola)
        XCTAssertGreaterThan(city.figures, 150)
        XCTAssertLessThan(city.root.children.count + city.span.children.count, 120, "shapes should be merged by material")
        // 271,000 ran at 60 fps on an iPhone 16e (slowest 1%: 54). Measure on a phone before raising this.
        XCTAssertLessThan(city.triangles, 290_000)
    }

    func testNothingButTheVansStandsOnTheRoad() {
        for name in ["water-seller", "cable-seller", "fabric-buyer", "market-shopper", "banana-porter"] {
            XCTAssertNotNil(Bundle.main.url(forResource: name, withExtension: "png"), name)
        }
        let track = Track.circleToMakola, city = City(track: track)
        for child in city.root.children where child.name.hasPrefix("people") {
            guard let mesh = (child as? ModelEntity)?.model?.mesh else { return XCTFail(child.name) }
            for model in mesh.contents.models { for part in model.parts { for p in part.positions {
                XCTAssertGreaterThan(track.clearance(of: Ground(Double(p.x), Double(p.z))), track.width / 2 + 0.4, child.name)
            } } }
        }
    }

    /// What is drawn must be what the engine lets a van drive on: nothing solid on the road or in the market
    /// lane, except the lorry and the cart, which are exactly where the engine has them.
    func testTheRoadAndTheLaneAreClearToDrive() {
        let track = Track.circleToMakola, city = City(track: track), street = Street.circleToMakola
        let places = stride(from: 0, to: track.length, by: 2.5).map { ($0, track.place(at: $0)) }.filter { $0.1.height < 0.15 }
        var near: [SIMD2<Int>: [Int]] = [:]
        for (i, p) in places.enumerated() { for x in -2...2 { for z in -2...2 { near[[Int(p.1.centre.x / 10) + x, Int(p.1.centre.z / 10) + z], default: []].append(i) } } }
        var found: Set<String> = []
        for child in city.root.children where child.name != "crowd" { for model in (child as? ModelEntity)?.model?.mesh.contents.models.map({ $0 }) ?? [] { for part in model.parts { for v in part.positions where v.y > 0.35 && v.y < 4 {
            for i in near[[Int(v.x / 10), Int(v.z / 10)]] ?? [] {
                let (s, q) = places[i], x = Double(v.x) - q.centre.x, z = Double(v.z) - q.centre.z
                guard abs(x * q.forward.x + z * q.forward.z) < 1.3 else { continue }
                let across = x * q.right.x + z * q.right.z
                let inLane = s > street.lane.from + street.lane.mouth && s < street.lane.to - street.lane.exit && across > street.lane.inner + 0.1 && across < street.lane.outer - 0.1
                guard abs(across) < track.width / 2 - 0.1 || inLane else { continue }
                if street.standing.contains(where: { abs($0.distance - s) < $0.halfLength + 2 && abs($0.offset - across) < $0.halfWidth + 0.5 }) { continue }
                found.insert("\(child.name) at \(Int(s)) m, \(Int(across)) across")
            }
        } } } }
        XCTAssertEqual(found.sorted(), [])
    }

    func testPeopleBesideTheRoadStayOnThePavement() {
        let stage = Stage(track: .circleToMakola), people = Bystanders(stage: stage).people
        XCTAssertGreaterThanOrEqual(people.count, 6)
        for p in people { XCTAssertGreaterThan(abs(p.offset), stage.track.width / 2 + 1) }
    }

    func testAMirroredVanHasTheSameShapeWithItsSidesSwapped() {
        let plain = Racer(Livery.all[0]).root.visualBounds(relativeTo: nil)
        Paint.mirrored = true; defer { Paint.mirrored = false }
        let van = Racer(Livery.all[0]), other = van.root.visualBounds(relativeTo: nil)
        XCTAssertEqual(van.wheelCount, 4)
        XCTAssertEqual(plain.min.x, -other.max.x, accuracy: 0.02); XCTAssertEqual(plain.max.z, other.max.z, accuracy: 0.02); XCTAssertEqual(plain.max.y, other.max.y, accuracy: 0.02)
        let mate = Mate(shirt: 0).root.visualBounds(relativeTo: nil)
        XCTAssertLessThan(mate.center.x, 0, "on the left of the van, which the flipped picture shows on the right")
    }

    func testTheMirroredRoadBuildsAndLeavesPaintAsItWas() {
        let session = RaceSession(defaults: UserDefaults(suiteName: "mirror-\(UUID().uuidString)")!), scene = RaceScene()
        scene.build(session)
        XCTAssertFalse(scene.mirrored); XCTAssertFalse(Paint.mirrored)
    }

    func testTheMateSaysWhatIsComing() {
        var race = Race(rivals: 0), signs: [Mate.Sign] = []
        XCTAssertEqual(Mate.sign(race), .circle)
        while race.phase != .finished { race.step(steer: Driver.good.steer(car: 0, in: race)); let s = Mate.sign(race); if signs.last != s { signs.append(s) } }
        XCTAssertTrue(signs.contains(.left) && signs.contains(.right))
        XCTAssertEqual(signs.last, .dance)
    }

    func testEveryTroTroLoadsWithFourWheelsThatTurn() {
        for livery in Livery.all {
            let racer = Racer(livery)
            XCTAssertEqual(racer.wheelCount, 4, livery.number)
            let wheel = racer.root.findEntity(named: "LeftRear"), before = wheel?.orientation
            racer.turnWheels(metres: 0.5, steer: 0)
            XCTAssertNotEqual(wheel?.orientation, before)
        }
        for name in ["Palm", "Fruit", "Prints", "Adjoa", "Workshop"] { XCTAssertNotNil(Model(name), name) }
    }

    /// Driving under the flyover: nothing hangs lower than a loaded van, and no column stands in the road.
    func testThereIsRoomToDriveUnderTheFlyover() throws {
        let track = Track.circleToMakola, c = try XCTUnwrap(track.crossing), city = City(track: track)
        for child in Array(city.span.children) + Array(city.root.children) where child.name.contains("flyover") || child.name.contains("concrete") || child.name.hasPrefix("span") {
            guard let mesh = (child as? ModelEntity)?.model?.mesh else { continue }
            for model in mesh.contents.models { for part in model.parts { for p in part.positions where p.y < 4.5 && p.y > 0.3 {
                for s in stride(from: c.under - 16, through: c.under + 16, by: 2) {
                    XCTAssertGreaterThan(track.place(at: s).centre.distance(to: Ground(Double(p.x), Double(p.z))), track.width / 2, child.name)
                }
            } } }
        }
    }

    /// The camera flies 7 to 11 m above the road, so no sign or bunting may hang there. (The flyover's own
    /// span may: it turns to glass.)
    func testNothingHangsWhereTheCameraFlies() {
        let track = Track.circleToMakola, city = City(track: track)
        var high: [(SIMD3<Float>, String)] = []
        for child in city.root.children { for model in (child as? ModelEntity)?.model?.mesh.contents.models.map({ $0 }) ?? [] { for part in model.parts {
            high += part.positions.filter { $0.y > 7 }.map { ($0, child.name) }
        } } }
        var found: Set<String> = []
        for s in stride(from: 0, to: track.length, by: 3) {
            let p = track.place(at: s), low = Float(p.height) + 7, top = Float(p.height) + 11.2
            for (v, name) in high where v.y > low && v.y < top && p.centre.distance(to: Ground(Double(v.x), Double(v.z))) < 4.5 { found.insert("\(name) at \(Int(s)) m") }
        }
        XCTAssertEqual(found.sorted(), [])
    }

    func testFrameTimesReportTheWorstOnePercent() {
        var f = FrameTimes()
        for _ in 0..<198 { f.add(1.0 / 60) }
        f.add(0.1); f.add(0.1)
        XCTAssertEqual(f.slowestFPS, 10, accuracy: 0.01)
        XCTAssertGreaterThan(f.averageFPS, 50)
    }
}
