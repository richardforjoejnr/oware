import RaceEngine
import RealityKit
import UIKit

/// The owner's 3D models (`Resources/Models`). Scenery is copied into the city's merged meshes, so a
/// stall costs no draw calls of its own; the vans stay whole, because their wheels turn.
@MainActor struct Model {
    struct Part { let hex: Int; let corners: [SIMD3<Float>] }
    let parts: [Part]

    static func load(_ name: String) -> Entity? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "usdz") else { return nil }
        return try? Entity.load(contentsOf: url)
    }

    /// Reads the triangles out of a model. Each mesh in the pack is named after its colour: "C9E5830".
    init?(_ name: String) {
        guard let root = Self.load(name) else { return nil }
        var found: [Part] = []
        func visit(_ e: Entity, _ colour: Int?) {
            var colour = colour
            if e.name.first == "C", e.name.count >= 7, let hex = Int(e.name.dropFirst().prefix(6), radix: 16) { colour = hex }
            if let mesh = e.components[ModelComponent.self]?.mesh, let colour {
                let m = e.transformMatrix(relativeTo: root)
                for model in mesh.contents.models { for part in model.parts {
                    guard let indices = part.triangleIndices?.elements else { continue }
                    let points = part.positions.elements.map { p -> SIMD3<Float> in let q = m * SIMD4(p, 1); return [q.x, q.y, q.z] }
                    found.append(Part(hex: colour, corners: indices.map { points[Int($0)] }))
                } }
            }
            for c in e.children { visit(c, colour) }
        }
        visit(root, nil)
        guard !found.isEmpty else { return nil }
        parts = found
    }
}

/// A racing tro-tro: the owner's model, with wheels that roll and steer. If a model will not load, the
/// plain van stands in for it.
@MainActor final class Racer {
    let root = Entity()
    private var front: [(Entity, simd_quatf)] = [], rear: [(Entity, simd_quatf)] = []
    private var rolled: Float = 0, steered: Float = 0

    init(_ livery: Livery) {
        root.name = "van-\(livery.number)"
        guard let model = Model.load("Trotro\(livery.number)") else { root.addChild(makeVan(livery)); return }
        root.addChild(model)
        for (names, isFront) in [(["LeftFront", "RightFront"], true), (["LeftRear", "RightRear"], false)] {
            for n in names { if let w = model.findEntity(named: n) { if isFront { front.append((w, w.orientation)) } else { rear.append((w, w.orientation)) } } }
        }
        // The words every tro-tro carries on its back window, and a yellow commercial plate.
        var words = MeshBuilder(), plate = MeshBuilder()
        words.quad([-0.78, 1.66, 2.15], [0.78, 1.66, 2.15], [0.78, 2.02, 2.15], [-0.78, 2.02, 2.15])
        plate.quad([-0.3, 0.33, 2.25], [0.3, 0.33, 2.25], [0.3, 0.51, 2.25], [-0.3, 0.51, 2.25])
        root.addChild(words.entity(Paint.painted(Paint.picture(512, 118) { Paint.write(livery.words, size: 62, color: StreetPaint.rgb(0xFFF0CF), centre: .init(x: 256, y: 59)); _ = $0 }, cutOut: true), name: "words"))
        root.addChild(plate.entity(Paint.painted(Paint.picture(320, 96) { c in
            Paint.fill(c, StreetPaint.rgb(0xF5B81C), 0, 0, 320, 96); Paint.write(livery.plate, size: 50, color: .black, centre: .init(x: 160, y: 48))
        }), name: "plate"))
    }

    var wheelCount: Int { front.count + rear.count }

    func turnWheels(metres: Double, steer: Double) {
        rolled = (rolled - Float(metres) / 0.407).truncatingRemainder(dividingBy: 2 * .pi)
        steered += (Float(-steer) * 0.45 - steered) * 0.3
        let roll = simd_quatf(angle: rolled, axis: [1, 0, 0]), turn = simd_quatf(angle: steered, axis: [0, 1, 0])
        for (w, rest) in front { w.orientation = rest * turn * roll }
        for (w, rest) in rear { w.orientation = rest * roll }
    }
}
