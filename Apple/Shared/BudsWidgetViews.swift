import SwiftUI
import WidgetKit

struct BudsEntry: TimelineEntry {
    let date: Date
    let snapshot: BudsSnapshot?
}

/// Widget layouts shared by iPhone and Mac. They mirror the app: thin battery lines and "Updated X ago".
struct BudsWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: BudsEntry

    var body: some View {
        Group {
            if let snap = entry.snapshot {
                switch family {
                case .systemMedium: medium(snap)
                case .accessoryRectangular: lockScreen(snap)
                default: small(snap)
                }
            } else {
                VStack(spacing: 4) {
                    Image(systemName: "earbuds").font(.title2).foregroundStyle(.secondary)
                    Text("Open Buds Client").font(.footnote.weight(.semibold))
                    Text("Open the app once to show battery").font(.caption).foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            }
        }
        .budsWidgetBackground()
    }

    private func updated(_ snap: BudsSnapshot) -> some View {
        Text("Updated \(snap.updatedAt.formatted(.relative(presentation: .numeric, unitsStyle: .abbreviated)))")
            .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
    }

    private func line(_ letter: String, _ percent: Int?, font: Font) -> some View {
        HStack(spacing: 8) {
            Text(letter).frame(width: 16, alignment: .leading)
            Capsule().fill(Color.budsTrack).frame(height: 4)
                .overlay(alignment: .leading) {
                    GeometryReader { g in
                        Capsule().fill(Color.primary)
                            .frame(width: g.size.width * CGFloat(min(max(percent ?? 0, 0), 100)) / 100)
                    }
                }
            Text(BudsText.percent(percent)).frame(width: 44, alignment: .trailing)
        }
        .font(font).monospacedDigit()
    }

    private func small(_ s: BudsSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(shortName(s)).font(.footnote.weight(.semibold)).lineLimit(1)
            Spacer(minLength: 6)
            VStack(spacing: 9) {
                line("L", s.leftBattery, font: .footnote)
                line("R", s.rightBattery, font: .footnote)
                line("C", s.caseBattery, font: .footnote)
            }
            Spacer(minLength: 6)
            updated(s)
        }
    }

    private func medium(_ s: BudsSnapshot) -> some View {
        HStack(spacing: 14) {
            VStack(spacing: 6) {
                BudsArtwork(deviceName: s.deviceName, colorId: s.colorId, height: 60)
                Text(shortName(s)).font(.footnote.weight(.semibold)).lineLimit(1)
                updated(s)
            }
            .frame(width: 116)
            VStack(spacing: 12) {
                line("L", s.leftBattery, font: .subheadline)
                line("R", s.rightBattery, font: .subheadline)
                line("C", s.caseBattery, font: .subheadline)
            }
        }
    }

    private func lockScreen(_ s: BudsSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(shortName(s)).font(.footnote.weight(.semibold)).lineLimit(1)
            Text("L \(BudsText.percent(s.leftBattery)) · R \(BudsText.percent(s.rightBattery)) · C \(BudsText.percent(s.caseBattery))")
                .font(.footnote).monospacedDigit().minimumScaleFactor(0.8).lineLimit(1)
        }
    }

    private func shortName(_ s: BudsSnapshot) -> String {
        s.deviceName.replacingOccurrences(of: "Galaxy ", with: "")
    }
}

extension View {
    @ViewBuilder func budsWidgetBackground() -> some View {
        if #available(iOS 17.0, macOS 14.0, *) {
            containerBackground(Color.budsCard, for: .widget)
        } else {
            padding().background(Color.budsCard)
        }
    }
}
