// Takes the Kente pattern out of two pictures (the cloth stays, in one plain colour) and draws the
// carved "?" for Riddles, which had a knot. Ghana's Copyright Act protects Kente and Adinkra designs
// (docs/DESIGN_PRINCIPLES.md). Ran once, on 2027-01-01; kept to show how the pictures were made.
// From ios/apps/lelu-oware:  swift art/plain_cloth.swift
import AppKit

let catalog = "Oware/Resources/Assets.xcassets/", android = "../../../android/apps/lelu-oware/src/main/res/drawable-nodpi/"
let space = CGColorSpace(name: CGColorSpace.sRGB)!
func canvas(_ w: Int, _ h: Int) -> CGContext { CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)! }
func save(_ c: CGContext, _ paths: [String], jpeg: Bool = false) {
    let data = NSBitmapImageRep(cgImage: c.makeImage()!).representation(using: jpeg ? .jpeg : .png, properties: jpeg ? [.compressionFactor: 0.85] : [:])!
    for p in paths { try! data.write(to: URL(fileURLWithPath: p)) }
}

func plain(_ path: String, _ outline: [(Double, Double)], colour: [Double], soft: Int, woven: Double = 0, to others: [String], jpeg: Bool) {
    let image = NSBitmapImageRep(data: try! Data(contentsOf: URL(fileURLWithPath: catalog + path)))!.cgImage!, W = image.width, H = image.height
    let c = canvas(W, H); c.draw(image, in: .init(x: 0, y: 0, width: W, height: H))
    let m = canvas(W, H); m.setFillColor(.white); m.move(to: .init(x: outline[0].0, y: Double(H) - outline[0].1))
    for p in outline.dropFirst() { m.addLine(to: .init(x: p.0, y: Double(H) - p.1)) }
    m.closePath(); m.fillPath()
    let px = c.data!.bindMemory(to: UInt8.self, capacity: W * H * 4), mask = m.data!.bindMemory(to: UInt8.self, capacity: W * H * 4)
    // Brightness with the squares' own brightness divided out leaves only the threads.
    var light = [Double](repeating: 0, count: W * H)
    for i in 0..<(W * H) { light[i] = 6 + Double(max(px[i * 4], max(px[i * 4 + 1], px[i * 4 + 2]))) }
    let before = light
    for y in 0..<H { for x in 0..<W where mask[(y * W + x) * 4] > 0 {
        var sum = 0.0, n = 0.0
        for dy in stride(from: -soft, through: soft, by: 1) { for dx in stride(from: -soft, through: soft, by: 1) {
            let u = x + dx, v = y + dy
            if u >= 0, v >= 0, u < W, v < H, mask[(v * W + u) * 4] > 0 { sum += before[v * W + u]; n += 1 }
        } }
        let i = y * W + x, a = Double(mask[i * 4]) / 255, photo = min(1.35, max(0.45, pow(before[i] / (sum / n), 0.8)))
        // Painted squares leave raised edges, so below `woven` the weave is drawn afresh.
        let thread = woven > 0 && Double(y) > woven ? 0.92 + 0.07 * sin(Double(y) * 2.1) + 0.05 * sin(Double(x) * 1.7 + Double(y) * 0.9) : photo
        for k in 0..<3 { px[i * 4 + k] = UInt8(min(255, Double(px[i * 4 + k]) * (1 - a) + colour[k] * thread * a)) }
    } }
    save(c, [catalog + path] + others, jpeg: jpeg)
}

plain("Board/heroTable.imageset/heroTable.jpg",
      [(1062, 594), (1150, 644), (1250, 696), (1340, 746), (1400, 781), (1400, 440), (1378, 452), (1376, 486), (1366, 505), (1340, 516), (1250, 543), (1130, 578)],
      colour: [150, 98, 44], soft: 5, to: [android + "hero_table.jpg"], jpeg: true)
plain("Journey/chapter-bonwire.imageset/chapter-bonwire.png",
      [(206, 246), (366, 232), (352, 275), (337, 302), (282, 418), (262, 436), (245, 458), (93, 442), (74, 420), (180, 297)],
      colour: [205, 152, 66], soft: 4, woven: 297, to: [android + "chapter_bonwire.png"], jpeg: false)

// The "?": a dark carved rim round pale wood, like the other carved icons.
let q = canvas(256, 256)
let font = NSFont.systemFont(ofSize: 210, weight: .heavy), ct = font as CTFont
var unit: UniChar = 63, glyph = CGGlyph(); CTFontGetGlyphsForCharacters(ct, &unit, &glyph, 1)
let raw = CTFontCreatePathForGlyph(ct, glyph, nil)!, box = raw.boundingBox
var move = CGAffineTransform(translationX: 128 - box.midX, y: 130 - box.midY)
let mark = raw.copy(using: &move)!
func stroke(_ width: CGFloat, _ r: CGFloat, _ g: CGFloat, _ b: CGFloat) { q.setLineJoin(.round); q.setLineWidth(width); q.setStrokeColor(.init(red: r, green: g, blue: b, alpha: 1)); q.addPath(mark); q.strokePath() }
q.saveGState(); q.setShadow(offset: .init(width: 0, height: -5), blur: 7, color: .init(red: 0, green: 0, blue: 0, alpha: 0.6)); stroke(62, 0.20, 0.09, 0.05); q.restoreGState()
stroke(54, 0.42, 0.20, 0.10); stroke(44, 0.31, 0.14, 0.07); stroke(12, 0.16, 0.07, 0.04)
q.saveGState(); q.addPath(mark); q.clip()
q.drawLinearGradient(CGGradient(colorsSpace: space, colors: [CGColor(red: 0.96, green: 0.70, blue: 0.30, alpha: 1), CGColor(red: 0.82, green: 0.50, blue: 0.16, alpha: 1)] as CFArray, locations: [0, 1])!, start: .init(x: 90, y: 230), end: .init(x: 150, y: 30), options: [])
for i in 0..<40 { q.setStrokeColor(.init(red: 0.5, green: 0.26, blue: 0.08, alpha: 0.14)); q.setLineWidth(1); q.move(to: .init(x: 0, y: Double(i) * 6.7)); q.addLine(to: .init(x: 256, y: Double(i) * 6.7 + sin(Double(i)) * 9)); q.strokePath() }
q.restoreGState()
save(q, [catalog + "Icons/wood-riddle.imageset/wood-riddle.png", android + "wood_riddle.png"])
