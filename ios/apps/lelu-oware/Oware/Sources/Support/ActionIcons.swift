import SwiftUI

/// The icons on Undo and Hint: an arrow turning back and a light bulb, drawn in a unit square and
/// stroked, so they read cleanly at button size and scale with Dynamic Type. They are plain signs on
/// purpose: Adinkra designs are protected in Ghana and need permission (docs/DESIGN_PRINCIPLES.md).
enum ActionIcon {
    /// An arrow turning back. Used for Undo.
    struct Back: Shape {
        func path(in rect: CGRect) -> Path {
            var p = Path()
            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: rect.minX + x * rect.width, y: rect.minY + y * rect.height) }
            p.move(to: pt(0.34, 0.12)); p.addLine(to: pt(0.10, 0.36)); p.addLine(to: pt(0.34, 0.60))
            p.move(to: pt(0.10, 0.36)); p.addLine(to: pt(0.62, 0.36))
            p.addCurve(to: pt(0.62, 0.88), control1: pt(0.98, 0.36), control2: pt(0.98, 0.88))
            p.addLine(to: pt(0.36, 0.88))
            return p
        }
    }

    /// A light bulb. Used for Hint.
    struct Bulb: Shape {
        func path(in rect: CGRect) -> Path {
            var p = Path()
            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: rect.minX + x * rect.width, y: rect.minY + y * rect.height) }
            p.move(to: pt(0.36, 0.72))
            p.addCurve(to: pt(0.20, 0.36), control1: pt(0.36, 0.58), control2: pt(0.20, 0.52))
            p.addCurve(to: pt(0.50, 0.06), control1: pt(0.20, 0.18), control2: pt(0.34, 0.06))
            p.addCurve(to: pt(0.80, 0.36), control1: pt(0.66, 0.06), control2: pt(0.80, 0.18))
            p.addCurve(to: pt(0.64, 0.72), control1: pt(0.80, 0.52), control2: pt(0.64, 0.58))
            p.closeSubpath()
            p.move(to: pt(0.38, 0.83)); p.addLine(to: pt(0.62, 0.83))
            p.move(to: pt(0.43, 0.94)); p.addLine(to: pt(0.57, 0.94))
            return p
        }
    }
}

/// A stroked icon sized like an SF Symbol.
struct ActionGlyph<S: Shape>: View {
    let shape: S
    var size: CGFloat = 20
    var lineWidth: CGFloat = 1.6
    var color: Color = Theme.ivoryDim

    var body: some View {
        shape
            .stroke(color, style: StrokeStyle(lineWidth: lineWidth, lineCap: .round, lineJoin: .round))
            .frame(width: size, height: size)
            .accessibilityHidden(true)
    }
}
