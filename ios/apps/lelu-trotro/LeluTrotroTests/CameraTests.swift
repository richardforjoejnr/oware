import RaceEngine
import Testing
import simd
@testable import LeluTrotro

@MainActor @Suite struct CameraTests {
    /// The owner plays upright, where the picture is narrow: in the market lane the van used to slide half out of it.
    @Test func theVanStaysInThePictureHeldUpright() {
        let t = Track.circleToMakola, lane = Street.circleToMakola.lane, (look, follow) = Stage.across(true)
        for s in stride(from: 0.0, to: t.length, by: 4) {
            let furthest = s > lane.from + 18 && s < lane.to - 20 ? [-5.75, 5.75, 11.3, 12.35] : [-5.75, 5.75]
            for offset in furthest { for rush in [0.0, 1] {
                // The same sums as Stage.chase, on the narrowest shape of iPhone.
                let ground = t.place(at: s).height * 0.7 + t.place(at: s + 11.5).height * 0.3
                func v(_ p: Ground, _ y: Double) -> SIMD3<Double> { [p.x, y, p.z] }
                let eye = v(t.place(at: s - 11 - rush * 0.6).offset(offset * follow), ground + 10.2 - rush)
                let ahead = simd_normalize(v(t.place(at: s + 11.5).offset(offset * look), ground + 0.6) - eye), right = simd_normalize(simd_cross(ahead, [0, 1, 0]))
                let p = v(t.place(at: s).offset(offset), t.place(at: s).height + 1) - eye
                let half = simd_dot(p, ahead) * tan((64 + rush * 9) * .pi / 360) * 402 / 874
                #expect(abs(simd_dot(p, right)) + 1.2 < half, "at \(s), \(offset) m across")
            } }
        }
    }

    @Test func theCityBuiltInPiecesIsTheSameCity() {
        let whole = City(track: .circleToMakola), pieces = City(planning: .circleToMakola)
        #expect(pieces.triangles == 0)
        while pieces.buildNext() {}
        #expect(pieces.triangles == whole.triangles && pieces.root.children.count == whole.root.children.count && pieces.crowd.count == whole.crowd.count)
    }
}
