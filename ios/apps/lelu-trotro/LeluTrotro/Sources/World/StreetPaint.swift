import UIKit

/// Accra's walls, shutters and hand-lettered signs, painted in code. Shop names are ours, in the
/// style of the real thing; the owner checks them (docs/CULTURE_SOURCES.md).
@MainActor enum StreetPaint {
    typealias C = CGContext
    nonisolated static func rgb(_ hex: Int) -> UIColor {
        UIColor(red: CGFloat(hex >> 16 & 255) / 255, green: CGFloat(hex >> 8 & 255) / 255, blue: CGFloat(hex & 255) / 255, alpha: 1)
    }
    static let cloths = [0x1F5FA8, 0xD9372B, 0xF2B21C, 0x1E7A4C, 0xE8702A, 0x6A2C7A, 0xF4E3C1, 0x0E8C8C].map { rgb($0) }

    /// Rain streaks and dust at the foot of a wall. The same every time.
    static func weather(_ c: C, _ w: CGFloat, _ h: CGFloat, seed: Int) {
        var n = UInt32(truncatingIfNeeded: seed &* 7919 &+ 17)
        func next() -> CGFloat { n = n &* 1_664_525 &+ 1_013_904_223; return CGFloat(n >> 16) / 65_536 }
        for _ in 0..<46 {
            Paint.fill(c, UIColor(red: 0.25, green: 0.17, blue: 0.10, alpha: 0.05 + next() * 0.10), next() * w, next() * h * 0.6, 3 + next() * 12, h * (0.08 + next() * 0.3))
        }
        for i in 0..<6 { Paint.fill(c, rgb(0xA4552C).withAlphaComponent(0.10), 0, h - CGFloat(i + 1) * h * 0.022, w, CGFloat(i + 1) * h * 0.022) }
    }

    static func sign(_ c: C, _ text: String, _ r: CGRect, back: UIColor, ink: UIColor) {
        Paint.fill(c, back, r.minX, r.minY, r.width, r.height, round: 5)
        let size = min(r.height * 0.66, r.width / (CGFloat(text.count) * 0.66))
        Paint.write(text, size: size, color: ink, centre: .init(x: r.midX, y: r.midY))
    }

    /// Hung cloth with a bold wax-print repeat.
    static func cloth(_ c: C, _ r: CGRect, _ i: Int) {
        let base = cloths[i % 8], mark = cloths[(i + 3) % 8]
        Paint.fill(c, base, r.minX, r.minY, r.width, r.height)
        let d = r.width / 2.2
        var y = r.minY + 3
        while y + d < r.maxY {
            c.setFillColor(mark.cgColor); c.fillEllipse(in: .init(x: r.midX - d / 2, y: y, width: d, height: d))
            c.setFillColor(base.cgColor); c.fillEllipse(in: .init(x: r.midX - d / 4, y: y + d / 4, width: d / 2, height: d / 2))
            y += d * 1.3
        }
    }

    /// An open shop front: dark inside, goods on shelves or cloth on the rail.
    static func shop(_ c: C, _ r: CGRect, _ i: Int, fabric: Bool) {
        Paint.fill(c, rgb(0x2A1A12), r.minX, r.minY, r.width, r.height)
        let n = fabric ? 7 : 9, w = r.width / CGFloat(n)
        if fabric {
            for k in 0..<n { cloth(c, .init(x: r.minX + CGFloat(k) * w + 1, y: r.minY + 4, width: w - 2, height: r.height * (k % 2 == 0 ? 0.82 : 0.66)), i + k) }
        } else {
            for row in 0..<3 {
                let y = r.minY + r.height * (0.12 + 0.28 * CGFloat(row)), h = r.height * 0.18
                for k in 0..<n { Paint.fill(c, cloths[(i + k * 3 + row) % 8], r.minX + CGFloat(k) * w + 2, y, w - 4, h, round: 2) }
                Paint.fill(c, rgb(0x8A5A33), r.minX, y + h, r.width, 4)
            }
        }
    }

    /// Two or three storeys of weathered concrete: long balconies behind pierced breeze blocks,
    /// louvred windows, shops below.
    static func block(wall: UIColor, name: String, shops: [String], fabric: Bool, floors: Int, seed: Int) -> UIImage {
        Paint.picture(1024, 768) { c in
            Paint.fill(c, wall, 0, 0, 1024, 768)
            let upper: CGFloat = 470, storey = (upper - 64) / CGFloat(floors)
            for f in 0..<floors {
                let y = 64 + CGFloat(f) * storey
                Paint.fill(c, rgb(0x5B4A3A), 0, y, 1024, storey * 0.55)                         // shaded balcony
                for k in 0..<8 {
                    let x = 18 + CGFloat(k) * 128
                    if k % 3 == 1 { Paint.fill(c, rgb(0x3F6F86), x + 12, y + 8, 62, storey * 0.5) } // painted door
                    else {
                        Paint.fill(c, rgb(0x2C2A2A), x, y + 10, 88, storey * 0.34)
                        for l in 0..<5 { Paint.fill(c, rgb(0x9DB0AE), x + 3, y + 14 + CGFloat(l) * storey * 0.062, 82, storey * 0.028) }
                    }
                    Paint.fill(c, wall, x + 104, y, 14, storey * 0.55)                          // column
                }
                if f % 2 == seed % 2 {   // washing and cloth over the rail
                    for k in 0..<4 { cloth(c, .init(x: 90 + CGFloat(k * 3 % 7) * 130, y: y + storey * 0.42, width: 44, height: storey * 0.4), seed + k) }
                }
                let top = y + storey * 0.55, h = storey * 0.36, cell = h / 2                    // breeze blocks
                Paint.fill(c, wall, 0, top, 1024, h)
                for k in 0..<Int(1024 / cell) { for r in 0..<2 {
                    c.setFillColor(rgb(0x6B5846).cgColor)
                    let q = CGRect(x: CGFloat(k) * cell + 3, y: top + CGFloat(r) * cell + 3, width: cell - 6, height: cell - 6)
                    c.move(to: .init(x: q.midX, y: q.minY)); c.addLine(to: .init(x: q.maxX, y: q.midY))
                    c.addLine(to: .init(x: q.midX, y: q.maxY)); c.addLine(to: .init(x: q.minX, y: q.midY)); c.fillPath()
                } }
            }
            Paint.write(name, size: min(50, 900 / (CGFloat(name.count) * 0.66)), color: rgb(0x7C1F18), centre: .init(x: 512, y: 32))
            let w = 1024 / CGFloat(shops.count), inks = [(0x0D5C3B, 0xFFF0CF), (0xF2B21C, 0x231208), (0x9E2A20, 0xFFF0CF), (0x1D4E89, 0xFFF0CF)]
            for (i, s) in shops.enumerated() {
                let x = CGFloat(i) * w, k = inks[(i + seed) % 4]
                sign(c, s, .init(x: x + 6, y: upper + 8, width: w - 12, height: 66), back: rgb(k.0), ink: rgb(k.1))
                shop(c, .init(x: x + 12, y: upper + 84, width: w - 24, height: 768 - upper - 84), seed + i * 2, fabric: fabric)
            }
            weather(c, 1024, 768, seed: seed)
        }
    }

    /// A single-storey painted kiosk or shipping container, ribbed, with a hatch and a name.
    static func kiosk(_ name: String, paint: UIColor, ink: UIColor, seed: Int) -> UIImage {
        Paint.picture(512, 384) { c in
            Paint.fill(c, paint, 0, 0, 512, 384)
            for i in 0..<32 { Paint.fill(c, UIColor(white: 0, alpha: 0.10), CGFloat(i) * 16, 0, 6, 384) }
            sign(c, name, .init(x: 14, y: 14, width: 484, height: 86), back: paint, ink: ink)
            shop(c, .init(x: 40, y: 122, width: 300, height: 170), seed, fabric: false)
            Paint.fill(c, rgb(0x6D4224), 30, 292, 320, 16)
            Paint.fill(c, UIColor(white: 0, alpha: 0.45), 380, 122, 96, 262)
            weather(c, 512, 384, seed: seed)
        }
    }

    static func wall(_ color: UIColor, seed: Int) -> UIImage {
        Paint.picture(256, 256) { c in Paint.fill(c, color, 0, 0, 256, 256); weather(c, 256, 256, seed: seed) }
    }

    /// Corrugated iron: ridges with rust creeping along the sheets.
    static func corrugated(_ color: UIColor, seed: Int) -> UIImage {
        Paint.picture(256, 256) { c in
            Paint.fill(c, color, 0, 0, 256, 256)
            weather(c, 256, 256, seed: seed); weather(c, 256, 256, seed: seed + 5)
            for i in 0..<16 { Paint.fill(c, UIColor(white: 0, alpha: 0.18), CGFloat(i) * 16, 0, 7, 256) }
            Paint.fill(c, UIColor(white: 0, alpha: 0.2), 0, 126, 256, 4)
        }
    }

    static func billboard(_ top: String, _ bottom: String, _ back: UIColor) -> UIImage {
        Paint.picture(768, 384) { c in
            Paint.fill(c, rgb(0xFFF0CF), 0, 0, 768, 384); Paint.fill(c, back, 12, 12, 744, 360)
            Paint.write(top, size: min(130, 1080 / CGFloat(top.count)), color: rgb(0xFFF0CF), centre: .init(x: 384, y: 150))
            Paint.write(bottom, size: min(50, 1080 / CGFloat(bottom.count)), color: rgb(0xF2B21C), centre: .init(x: 384, y: 290))
        }
    }

    static func sacks() -> UIImage {
        Paint.picture(512, 512) { c in
            Paint.fill(c, rgb(0x6A4B30), 0, 0, 512, 512)
            for row in 0..<6 { for k in -1..<4 {
                let x = CGFloat(k) * 150 + (row % 2 == 0 ? 0 : 75), y = CGFloat(row) * 86
                Paint.fill(c, rgb(0xCDB48C), x + 3, y + 3, 144, 80, round: 34)
                for s in 0..<3 { Paint.fill(c, cloths[(row + k + s + 1) % 6].withAlphaComponent(0.55), x + 40 + CGFloat(s) * 24, y + 4, 7, 78) }
            } }
        }
    }

    static func taxiSide() -> UIImage {
        Paint.picture(512, 256) { c in   // the four corners painted orange, the middle left its own colour
            Paint.fill(c, rgb(0x2C2F36), 0, 0, 512, 256); Paint.fill(c, rgb(0xF08A1D), 0, 0, 150, 256); Paint.fill(c, rgb(0xF08A1D), 362, 0, 150, 256)
            Paint.fill(c, UIColor(white: 0.7, alpha: 1), 170, 90, 40, 12); Paint.fill(c, UIColor(white: 0.7, alpha: 1), 290, 90, 40, 12)
        }
    }
}
