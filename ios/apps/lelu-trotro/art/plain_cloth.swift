// Makes the patchwork cloth on the home picture plain, because it looked like Kente, whose designs need
// permission in Ghana (docs/DESIGN_PRINCIPLES.md). Ran once, on 2027-01-01; kept to show how it was done.
// From this app's folder:  swift art/plain_cloth.swift
import AppKit
let path = "LeluTrotro/Resources/Assets.xcassets/hero.imageset/hero.jpg"
let image = NSBitmapImageRep(data: try! Data(contentsOf: URL(fileURLWithPath: path)))!.cgImage!, W = image.width, H = image.height
func canvas() -> CGContext { CGContext(data: nil, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)! }
let c = canvas(); c.draw(image, in: .init(x: 0, y: 0, width: W, height: H))
let px = c.data!.bindMemory(to: UInt8.self, capacity: W * H * 4)
let cloths: [([(Double, Double)], [Double])] = [
    ([(0, 374), (18, 372), (18, 556), (0, 546)], [176, 62, 44]), ([(33, 370), (75, 366), (84, 552), (35, 557)], [214, 152, 50]), ([(75, 366), (131, 356), (131, 540), (84, 552)], [46, 110, 116]),
    ([(44, 704), (108, 656), (157, 662), (92, 714)], [226, 170, 74]), ([(92, 714), (157, 662), (159, 800), (100, 892)], [206, 148, 56]),
    ([(408, 108), (460, 108), (460, 140), (440, 135), (410, 162)], [196, 130, 48]), ([(462, 108), (512, 108), (512, 168), (488, 180), (470, 160)], [176, 62, 44]),
    ([(407, 766), (424, 772), (424, 808), (407, 866)], [222, 150, 34]),
]
for (shape, colour) in cloths {
    let m = canvas(); m.setFillColor(.white)
    for (i, p) in shape.enumerated() { let q = CGPoint(x: p.0 / 1.6, y: Double(H) - (830 + p.1 / 1.6)); if i == 0 { m.move(to: q) } else { m.addLine(to: q) } }
    m.closePath(); m.fillPath()
    let mask = m.data!.bindMemory(to: UInt8.self, capacity: W * H * 4)
    // The cloth's own light, averaged wide enough to lose the squares; folds come back as soft waves.
    var out: [(Int, [Double])] = []
    for y in 800..<H { for x in 0..<(W / 2) where mask[(y * W + x) * 4] > 0 {
        var sum = 0.0, n = 0.0
        for dy in stride(from: -18, through: 18, by: 3) { for dx in stride(from: -4, through: 4, by: 2) {
            let u = x + dx, v = y + dy
            if u >= 0, v >= 0, u < W, v < H, mask[(v * W + u) * 4] > 0 { let i = (v * W + u) * 4; sum += Double(px[i]) * 0.5 + Double(px[i + 1]) * 0.4 + Double(px[i + 2]) * 0.1; n += 1 }
        } }
        let fold = (0.72 + sum / n / 150 * 0.30) * (1 + 0.05 * sin(Double(x) * 0.55)), a = Double(mask[(y * W + x) * 4]) / 255, i = (y * W + x) * 4
        out.append((i, (0..<3).map { Double(px[i + $0]) * (1 - a) + colour[$0] * fold * a }))
    } }
    for (i, v) in out { for k in 0..<3 { px[i + k] = UInt8(max(0, min(255, v[k]))) } }
}
try! NSBitmapImageRep(cgImage: c.makeImage()!).representation(using: .jpeg, properties: [.compressionFactor: 0.88])!.write(to: URL(fileURLWithPath: path))
