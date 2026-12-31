import RaceEngine
import RealityKit
import XCTest
@testable import LeluTrotro

@MainActor final class WorldTests: XCTestCase {
    func testTheStreetIsAsBusyAsPlannedInFewDrawCalls() {
        let city = City(track: .circleToMakola)
        XCTAssertGreaterThan(city.figures, 200)
        XCTAssertLessThan(city.root.children.count, 80, "shapes should be merged by material")
        XCTAssertLessThan(city.triangles, 150_000)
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

    func testFrameTimesReportTheWorstOnePercent() {
        var f = FrameTimes()
        for _ in 0..<198 { f.add(1.0 / 60) }
        f.add(0.1); f.add(0.1)
        XCTAssertEqual(f.slowestFPS, 10, accuracy: 0.01)
        XCTAssertGreaterThan(f.averageFPS, 50)
    }
}
