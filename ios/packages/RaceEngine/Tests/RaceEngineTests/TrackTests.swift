import Foundation
import Testing
@testable import RaceEngine

@Suite struct TrackTests {
    let track = Track.circleToMakola
    var everyMetre: [Double] { (0..<Int(track.length)).map(Double.init) }

    @Test func distanceAlongIsRealMetres() {
        #expect(track.length == 1000)
        let walked = everyMetre.reduce(0) {
            $0 + track.place(at: $1).centre.distance(to: track.place(at: $1 + 1).centre)
        }
        #expect(abs(walked - 1000) < 1)
    }

    @Test func theSeamIsSmooth() {
        let a = track.place(at: track.length - 0.01), b = track.place(at: 0.01)
        #expect(a.centre.distance(to: b.centre) < 0.05)
        #expect(a.forward.x * b.forward.x + a.forward.z * b.forward.z > 0.9999)
    }

    @Test func distancesWrapBothWays() {
        #expect(track.wrap(1050) == 50)
        #expect(track.wrap(-50) == 950)
        #expect(track.wrap(1000) == 0)
        #expect(track.wrap(-1e-18) == 0)
    }

    @Test func noBendIsTooTightForTheRoad() {
        let tightest = everyMetre.map { abs(track.place(at: $0).curvature) }.max()!
        #expect(1 / tightest > 27, "tightest radius \(1 / tightest) m")
    }

    @Test func itIsAFigureOfEightWithBendsBothWays() {
        let turns = everyMetre.map { track.place(at: $0).curvature }
        #expect(abs(turns.reduce(0, +)) < 0.05, "the two loops should cancel out")
        #expect(turns.count { $0 > 0.008 } > 150 && turns.count { $0 < -0.008 } > 150)
    }

    @Test func itPassesOverItselfWithRoomForAVan() throws {
        let c = try #require(track.crossing), low = track.place(at: c.under), high = track.place(at: c.over)
        #expect(low.centre.distance(to: high.centre) < 3)
        #expect(low.height == 0)
        #expect(high.height > 7, "a loaded tro-tro is 3 m and the deck over 1 m thick")
        #expect(abs(low.forward.x * high.forward.x + low.forward.z * high.forward.z) < 0.2, "it should cross squarely")
    }

    @Test func theRampsAreGentleAndTheStartIsFlat() {
        #expect(everyMetre.allSatisfy { abs(track.place(at: $0).slope) < 0.14 && track.place(at: $0).height >= 0 })
        #expect(track.place(at: 0).height == 0 && track.place(at: 900).height == 0)
        for s in everyMetre {
            let climb = track.place(at: s + 1).height - track.place(at: s).height
            #expect(abs(climb - track.place(at: s + 0.5).slope) < 0.01)
        }
    }

    @Test func rightIsRight() {
        // At the start the race heads away from the viewer (-z), so right is +x.
        let p = track.place(at: 0)
        #expect(p.forward.z < -0.9)
        #expect(p.offset(5).x > p.centre.x + 4)
    }

    @Test func apartFromTheFlyoverTheRoadKeepsClearOfItself() {
        for s in stride(from: 0.0, to: 1000, by: 10) {
            for t in stride(from: s + 100, to: min(1000, s + 900), by: 10) {
                let a = track.place(at: s), b = track.place(at: t), gap = a.centre.distance(to: b.centre)
                #expect(gap > 32 || abs(a.height - b.height) > 0.01 || a.height == 0 && gap > 32, "\(s) and \(t) are \(gap) m apart")
                if a.centre.distance(to: b.centre) < 16 { #expect(abs(a.height - b.height) > 6, "\(s) and \(t)") }
            }
        }
    }
}
