import Foundation
import Testing
@testable import RaceEngine

@Suite struct TrackTests {
    let track = Track.circleToMakola
    var everyMetre: [Double] { (0..<Int(track.length)).map(Double.init) }

    @Test func distanceAlongIsRealMetres() {
        #expect(track.length == 1200)
        let walked = everyMetre.reduce(0) {
            $0 + track.place(at: $1).centre.distance(to: track.place(at: $1 + 1).centre)
        }
        #expect(abs(walked - 1200) < 1)
    }

    @Test func theSeamIsSmooth() {
        let a = track.place(at: track.length - 0.01), b = track.place(at: 0.01)
        #expect(a.centre.distance(to: b.centre) < 0.05)
        #expect(a.forward.x * b.forward.x + a.forward.z * b.forward.z > 0.9999)
    }

    @Test func distancesWrapBothWays() {
        #expect(track.wrap(1250) == 50)
        #expect(track.wrap(-50) == 1150)
        #expect(track.wrap(1200) == 0)
        #expect(track.wrap(-1e-18) == 0)
    }

    @Test func noBendIsTooTightForTheRoad() {
        let tightest = everyMetre.map { abs(track.place(at: $0).curvature) }.max()!
        #expect(1 / tightest > 40, "tightest radius \(1 / tightest) m")
    }

    @Test func itIsOneRightHandedLoopWithALeftInMakola() {
        let turns = everyMetre.map { track.place(at: $0).curvature }
        #expect(abs(turns.reduce(0, +) - 2 * .pi) < 0.05)
        #expect(turns.contains { $0 < -0.002 })
    }

    @Test func rightIsRight() {
        // At the start the race heads away from the viewer (-z), so right is +x.
        let p = track.place(at: 0)
        #expect(p.forward.z < -0.9)
        #expect(p.offset(5).x > p.centre.x + 4)
    }

    @Test func theRoadNeverRunsIntoItself() {
        for s in stride(from: 0.0, to: 1200, by: 10) {
            for t in stride(from: s + 100, to: min(1200, s + 1100), by: 10) {
                #expect(track.place(at: s).centre.distance(to: track.place(at: t).centre) > 45)
            }
        }
    }
}
