import RealityKit
import UIKit

/// Materials and the pictures painted onto them. Everything is matt, like painted wood.
@MainActor enum Paint {
    static let yellow = UIColor(red: 0.965, green: 0.722, blue: 0.141, alpha: 1)
    static let teal = UIColor(red: 0.027, green: 0.341, blue: 0.353, alpha: 1)
    static let red = UIColor(red: 0.702, green: 0.196, blue: 0.149, alpha: 1)
    static let cream = UIColor(red: 1, green: 0.941, blue: 0.812, alpha: 1)

    static func flat(_ color: UIColor) -> any Material {
        var m = PhysicallyBasedMaterial()
        m.baseColor = .init(tint: color); m.roughness = 0.95; m.metallic = 0.0
        return m
    }

    /// True while the mirrored road is being painted. That race shows its whole picture flipped, so every
    /// sign is painted backwards here and reads the right way on the screen.
    static var mirrored = false

    private static func flip(_ image: UIImage) -> UIImage {
        let w = CGFloat(image.cgImage?.width ?? 1), h = CGFloat(image.cgImage?.height ?? 1)
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        return UIGraphicsImageRenderer(size: .init(width: w, height: h), format: format).image { c in
            c.cgContext.translateBy(x: w, y: 0); c.cgContext.scaleBy(x: -1, y: 1)
            image.draw(in: .init(x: 0, y: 0, width: w, height: h))
        }
    }

    static func painted(_ image: UIImage, cutOut: Bool = false) -> any Material {
        var m = PhysicallyBasedMaterial()
        guard let cg = (mirrored ? flip(image) : image).cgImage,
              let texture = try? TextureResource(image: cg, options: .init(semantic: .color)) else { return flat(.magenta) }
        m.baseColor = .init(texture: .init(texture)); m.roughness = 0.95; m.metallic = 0.0
        if cutOut {
            m.blending = .transparent(opacity: 1.0)   // the picture's own alpha does the cutting
            m.opacityThreshold = 0.5
            m.faceCulling = .none
        }
        return m
    }

    static func picture(_ w: CGFloat, _ h: CGFloat, _ draw: @escaping (CGContext) -> Void) -> UIImage {
        let format = UIGraphicsImageRendererFormat(); format.scale = 1
        return UIGraphicsImageRenderer(size: .init(width: w, height: h), format: format).image { draw($0.cgContext) }
    }

    static func fill(_ c: CGContext, _ color: UIColor, _ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat, round r: CGFloat = 0) {
        c.setFillColor(color.cgColor)
        c.addPath(UIBezierPath(roundedRect: .init(x: x, y: y, width: w, height: h), cornerRadius: r).cgPath)
        c.fillPath()
    }

    static func write(_ text: String, size: CGFloat, color: UIColor, centre: CGPoint, outline: UIColor? = nil) {
        let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: size, weight: .black), .foregroundColor: color]
        let s = (text as NSString).size(withAttributes: a)
        let at = CGPoint(x: centre.x - s.width / 2, y: centre.y - s.height / 2)
        if let outline {
            var o = a; o[.foregroundColor] = outline   // a ring of copies: a stroked outline spikes at sharp corners
            for i in 0..<24 {
                let t = Double(i) / 24 * 2 * .pi, r = size * 0.09
                (text as NSString).draw(at: .init(x: at.x + cos(t) * r, y: at.y + sin(t) * r), withAttributes: o)
            }
        }
        (text as NSString).draw(at: at, withAttributes: a)
    }

    // MARK: Van

    static func vanBack(body: UIColor, lower: UIColor, number: String) -> UIImage {
        picture(512, 512) { c in
            fill(c, body, 0, 0, 512, 512); fill(c, lower, 0, 390, 512, 122)
            fill(c, UIColor(white: 0.12, alpha: 1), 56, 40, 400, 150, round: 26)
            fill(c, UIColor(red: 0.35, green: 0.45, blue: 0.5, alpha: 1), 70, 52, 372, 60, round: 18)
            for y in [212.0, 232, 372] { fill(c, red, 0, y, 512, 11) }
            for x in [18.0, 436] {
                fill(c, UIColor(white: 0.15, alpha: 1), x, 262, 58, 104, round: 8)
                fill(c, UIColor(red: 0.9, green: 0.12, blue: 0.08, alpha: 1), x + 6, 268, 46, 60, round: 6)
                fill(c, .orange, x + 6, 332, 46, 28, round: 6)
            }
            write(number, size: 118, color: .black, centre: .init(x: 256, y: 308), outline: .white)
        }
    }

    static func vanSide(body: UIColor, lower: UIColor, number: String) -> UIImage {
        picture(1024, 512) { c in
            fill(c, body, 0, 0, 1024, 512); fill(c, lower, 0, 390, 1024, 122)
            for i in 0..<4 { fill(c, UIColor(white: 0.13, alpha: 1), 40 + CGFloat(i) * 245, 44, 210, 140, round: 20) }
            for y in [212.0, 232] { fill(c, red, 0, y, 1024, 11) }
            write(number, size: 130, color: .black, centre: .init(x: 760, y: 315), outline: .white)
        }
    }

    // MARK: Street

    static func banner(_ text: String) -> UIImage {
        picture(1024, 128) { c in
            fill(c, UIColor(red: 0.07, green: 0.30, blue: 0.21, alpha: 1), 0, 0, 1024, 128)
            fill(c, yellow, 0, 0, 1024, 10); fill(c, yellow, 0, 118, 1024, 10)
            write(text, size: 76, color: cream, centre: .init(x: 512, y: 64))
        }
    }

    static var sky: UIImage {
        picture(16, 512) { c in
            let colors = [UIColor(red: 0.42, green: 0.62, blue: 0.82, alpha: 1), UIColor(red: 0.74, green: 0.85, blue: 0.91, alpha: 1),
                          UIColor(red: 1, green: 0.97, blue: 0.88, alpha: 1), UIColor(red: 0.85, green: 0.70, blue: 0.50, alpha: 1)].map(\.cgColor)
            let g = CGGradient(colorsSpace: nil, colors: colors as CFArray, locations: [0, 0.38, 0.5, 0.56])!
            c.drawLinearGradient(g, start: .zero, end: .init(x: 0, y: 512), options: .drawsAfterEndLocation)
        }
    }
}
