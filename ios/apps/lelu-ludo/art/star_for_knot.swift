// Puts a brass star where the owner's art had a four-loop knot. The knot is an Adinkra, and Ghana's
// Copyright Act protects those designs (docs/DESIGN_PRINCIPLES.md). Run from ios/apps/lelu-ludo after
// make_art.py, which cuts the pictures from the originals:  swift art/star_for_knot.swift
// Run it once on freshly cut pictures; a second run only redraws the same stars.
import AppKit

struct Spot { let x, y, w, h: Int; var lean = 0.0, star = true }
let catalog = "LeluLudo/Resources/Assets.xcassets/"
let jobs: [(String, [Spot])] = [
    ("Art/MenuTitle.imageset/MenuTitle.png", [Spot(x: 39, y: 64, w: 83, h: 98)]),
    ("Art/DiceCup.imageset/DiceCup.png", [Spot(x: 71, y: 178, w: 61, h: 59)]),
    ("Art/BoardPlaque.imageset/BoardPlaque.png", [Spot(x: 226, y: 42, w: 72, h: 63), Spot(x: 905, y: 42, w: 74, h: 63)]),
    ("Art/BoardBox.imageset/BoardBox.png", [Spot(x: 309, y: 542, w: 55, h: 61, lean: -0.2), Spot(x: 751, y: 449, w: 54, h: 60, lean: -0.2), Spot(x: 123, y: 530, w: 14, h: 62, star: false)]),
    ("SplashContent.imageset/SplashContent.png", [Spot(x: 401, y: 1381, w: 65, h: 71, lean: -0.2), Spot(x: 893, y: 1277, w: 65, h: 69, lean: -0.2), Spot(x: 197, y: 1369, w: 16, h: 70, star: false)]),
]

for (path, spots) in jobs {
    let url = URL(fileURLWithPath: catalog + path)
    guard let data = try? Data(contentsOf: url), let image = NSBitmapImageRep(data: data)?.cgImage else { fatalError("missing \(path)") }
    let W = image.width, H = image.height
    let c = CGContext(data: nil, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    c.draw(image, in: .init(x: 0, y: 0, width: W, height: H))
    let px = c.data!.bindMemory(to: UInt8.self, capacity: W * H * 4)
    for s in spots {
        // Fill the patch smoothly from the wood round its edge, then put some grain back.
        var v = [[Double]](repeating: [Double](repeating: 0, count: 3), count: (s.w + 2) * (s.h + 2))
        func row(_ i: Int, _ j: Int) -> Int { s.y - 1 + j + Int((s.lean * (Double(i) - Double(s.w) / 2)).rounded()) }     // the patch leans as the box does
        func at(_ i: Int, _ j: Int) -> Int { j * (s.w + 2) + i }
        for j in 0..<(s.h + 2) { for i in 0..<(s.w + 2) {
            let p = (row(i, j) * W + s.x - 1 + i) * 4
            // A bright edge (a carving's rim) must not bleed in, so the border is held to dark wood.
            v[at(i, j)] = (0..<3).map { min(Double(px[p + $0]), (s.star ? [72, 38, 22] : [104, 56, 32])[$0]) }
        } }
        for _ in 0..<500 { for j in 1...s.h { for i in 1...s.w { for k in 0..<3 {
            v[at(i, j)][k] = (v[at(i - 1, j)][k] + v[at(i + 1, j)][k] + v[at(i, j - 1)][k] + v[at(i, j + 1)][k]) / 4
        } } } }
        for j in 1...s.h { for i in 1...s.w {
            let p = (row(i, j) * W + s.x - 1 + i) * 4, y = Double(j)
            let grain = 1 + 0.10 * sin(y * 1.9 + sin(Double(i) * 0.11) * 1.3) + 0.06 * sin(y * 4.3 + Double(i) * 0.05)
            for k in 0..<3 { px[p + k] = UInt8(max(0, min(255, v[at(i, j)][k] * grain))) }
            if s.star { px[p + 3] = 255 }
        } }
        guard s.star else { continue }
        let cx = Double(s.x) + Double(s.w) / 2, cy = Double(H) - Double(s.y) - Double(s.h) / 2, r = Double(min(s.w, s.h)) * 0.47
        func star(_ r: Double) -> CGPath {
            let p = CGMutablePath()
            for n in 0..<10 {
                let a = Double.pi / 2 + Double(n) * .pi / 5, q = n % 2 == 0 ? r : r * 0.42
                let x = cos(a) * q, pt = CGPoint(x: cx + x, y: cy + sin(a) * q - r * 0.05 - s.lean * x)
                if n == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
            }
            p.closeSubpath(); return p
        }
        c.saveGState()
        c.setShadow(offset: .init(width: r * 0.06, height: -r * 0.12), blur: r * 0.2, color: .init(red: 0, green: 0, blue: 0, alpha: 0.9))
        c.setFillColor(.init(red: 0.45, green: 0.28, blue: 0.1, alpha: 1)); c.addPath(star(r)); c.fillPath()
        c.restoreGState()
        c.saveGState(); c.addPath(star(r * 0.95)); c.clip()
        let brass = CGGradient(colorsSpace: nil, colors: [CGColor(red: 0.85, green: 0.64, blue: 0.30, alpha: 1), CGColor(red: 0.66, green: 0.45, blue: 0.17, alpha: 1)] as CFArray, locations: [0, 1])!
        c.drawLinearGradient(brass, start: .init(x: cx, y: cy + r), end: .init(x: cx, y: cy - r), options: [])
        c.restoreGState()
        c.setStrokeColor(.init(red: 0.95, green: 0.78, blue: 0.45, alpha: 0.6)); c.setLineWidth(max(0.6, r * 0.03)); c.addPath(star(r * 0.9)); c.strokePath()
    }
    try! NSBitmapImageRep(cgImage: c.makeImage()!).representation(using: .png, properties: [:])!.write(to: url)
}
