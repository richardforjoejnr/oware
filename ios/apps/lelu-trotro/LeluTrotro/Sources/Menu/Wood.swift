import SwiftUI

/// Lelu Oware's wood, for menus and cards (docs/DESIGN_PRINCIPLES.md): flat dark planks, bone lettering,
/// and red, gold and green only as three small inlaid dots.
struct WoodSurface: View {
    var cornerRadius: CGFloat = 16
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        ZStack {
            GeometryReader { geo in Image("wood").resizable().scaledToFill().frame(width: geo.size.width, height: geo.size.height).clipped() }
            LinearGradient(colors: [Look.night.opacity(0.38), Look.night.opacity(0.58)], startPoint: .top, endPoint: .bottom)
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(Look.night.opacity(0.7), lineWidth: 1))
        .overlay(shape.inset(by: 1).strokeBorder(Look.ivory.opacity(0.08), lineWidth: 1))
        .shadow(color: Look.night.opacity(0.55), radius: 6, y: 3)
    }
}

struct WoodPlank: View {
    let title: LocalizedStringKey
    var subtitle: String?
    let glyph: String
    var height: CGFloat = 56
    /// Half the width: two stand side by side.
    var half = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: half ? 10 : 14) {
                Image("wood-\(glyph)").resizable().scaledToFit().frame(width: half ? 26 : 32, height: half ? 26 : 32).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(height >= 64 ? .title2.weight(.semibold) : .headline).foregroundStyle(Look.ivory)
                    if let subtitle { Text(subtitle).font(.footnote).foregroundStyle(Look.ivory.opacity(0.92)) }
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: half ? 0 : 8)
                if !half { HStack(spacing: 4) { ForEach([Look.red, Look.brass, Look.leaf], id: \.self) { Circle().fill($0).frame(width: 4, height: 4) } }.accessibilityHidden(true) }
            }
            .padding(.horizontal, half ? 14 : 18).padding(.vertical, 8).frame(maxWidth: .infinity, minHeight: height, maxHeight: half ? .infinity : nil)
            .background(WoodSurface()).contentShape(Rectangle())
        }
        .buttonStyle(PressLift())
    }
}

struct PressLift: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.scaleEffect(configuration.isPressed ? 0.98 : 1).brightness(configuration.isPressed ? -0.06 : 0)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}
