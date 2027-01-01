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

    /// The camera flies 7 to 10 m above the road, so no sign or bunting may hang there. (The flyover's own
    /// span may: it turns to glass.)
    func testNothingHangsWhereTheCameraFlies() {
        let track = Track.circleToMakola, city = City(track: track)
        var high: [(SIMD3<Float>, String)] = []
        for child in city.root.children { for model in (child as? ModelEntity)?.model?.mesh.contents.models.map({ $0 }) ?? [] { for part in model.parts {
            high += part.positions.filter { $0.y > 7 }.map { ($0, child.name) }
        } } }
        var found: Set<String> = []
        for s in stride(from: 0, to: track.length, by: 3) {
            let p = track.place(at: s), low = Float(p.height) + 7, top = Float(p.height) + 10.4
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
