import SwiftUI
import WidgetKit

struct BudsEntry: TimelineEntry {
    let date: Date
    let snapshot: BudsSnapshot?
}

struct BudsTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> BudsEntry {
        BudsEntry(date: Date(), snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (BudsEntry) -> Void) {
        let snap = SharedBudsStore.load() ?? (context.isPreview ? .placeholder : nil)
        completion(BudsEntry(date: Date(), snapshot: snap))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<BudsEntry>) -> Void) {
        let now = Date()
        let entry = BudsEntry(date: now, snapshot: SharedBudsStore.load())
        let nextRefresh = Calendar.current.date(byAdding: .minute, value: 15, to: now) ?? now.addingTimeInterval(900)
        completion(Timeline(entries: [entry], policy: .after(nextRefresh)))
    }
}

struct BudsWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: BudsEntry

    var body: some View {
        Group {
            if let snap = entry.snapshot {
                switch family {
                case .systemMedium:
                    mediumView(snap)
                case .accessoryRectangular:
                    accessoryRectangularView(snap)
                default:
                    smallView(snap)
                }
            } else {
                emptyView
            }
        }
        .widgetBackground()
    }

    // MARK: - Small

    private func smallView(_ snap: BudsSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "earbuds")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.tint)
                Text(snap.deviceName)
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
            }

            HStack(spacing: 8) {
                compactBattery(label: "L", percent: snap.leftBattery)
                compactBattery(label: "R", percent: snap.rightBattery)
                compactBattery(label: "Case", percent: snap.caseBattery)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            HStack {
                Text(snap.isCaseClosed ? "Closed" : "Open")
                    .foregroundStyle(snap.isCaseClosed ? .purple : .teal)
                Spacer()
                Text(snap.updatedAt, style: .relative)
                    .foregroundStyle(.secondary)
            }
            .font(.system(size: 10).monospacedDigit())
            .lineLimit(1)
        }
        .padding(2)
    }

    // MARK: - Medium

    private func mediumView(_ snap: BudsSnapshot) -> some View {
        VStack(spacing: 12) {
            HStack {
                HStack(spacing: 6) {
                    Image(systemName: "earbuds")
                        .font(.headline)
                        .foregroundStyle(.tint)
                    Text(snap.deviceName)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                }
                Spacer()
                HStack(spacing: 6) {
                    if let profile = snap.audioProfile {
                        pill(profile, color: .green)
                    }
                    pill(snap.isCaseClosed ? "Closed" : "Open", color: snap.isCaseClosed ? .purple : .teal)
                }
            }

            HStack(spacing: 16) {
                widgetRing(title: "Left", icon: "earbud.left", percent: snap.leftBattery)
                widgetRing(title: "Right", icon: "earbud.right", percent: snap.rightBattery)
                widgetRing(title: "Case", icon: "earbuds.case", percent: snap.caseBattery)
            }

            HStack {
                Text("Updated")
                Text(snap.updatedAt, style: .relative)
                Text("ago")
                Spacer()
                Text("Tap to refresh")
            }
            .font(.system(size: 10).monospacedDigit())
            .foregroundStyle(.secondary)
        }
        .padding(2)
    }

    // MARK: - Lock Screen

    private func accessoryRectangularView(_ snap: BudsSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(snap.deviceName)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
            Text("L \(fmt(snap.leftBattery)) · R \(fmt(snap.rightBattery)) · C \(fmt(snap.caseBattery))")
                .font(.caption2.monospacedDigit())
            Text(snap.isCaseClosed ? "Case closed" : "Case open")
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
    }

    // MARK: - Empty

    private var emptyView: some View {
        VStack(spacing: 6) {
            Image(systemName: "earbuds.case")
                .font(.title2)
                .foregroundStyle(.secondary)
            Text("Open Buds Spike")
                .font(.caption.weight(.semibold))
            Text("Scan once to show battery")
                .font(.caption2)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
    }

    // MARK: - Subviews

    private func compactBattery(label: String, percent: Int?) -> some View {
        VStack(spacing: 4) {
            ZStack {
                Circle()
                    .stroke(Color.secondary.opacity(0.2), lineWidth: 4)
                if let percent {
                    Circle()
                        .trim(from: 0, to: CGFloat(percent) / 100.0)
                        .stroke(color(for: percent), style: StrokeStyle(lineWidth: 4, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
                Text(percent.map { "\($0)" } ?? "--")
                    .font(.system(size: 11, weight: .semibold, design: .rounded).monospacedDigit())
            }
            .frame(width: 38, height: 38)
            Text(label)
                .font(.system(size: 10, weight: .medium))
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    private func widgetRing(title: String, icon: String, percent: Int?) -> some View {
        VStack(spacing: 4) {
            ZStack {
                Circle()
                    .stroke(Color.secondary.opacity(0.2), lineWidth: 5)
                if let percent {
                    Circle()
                        .trim(from: 0, to: CGFloat(percent) / 100.0)
                        .stroke(color(for: percent), style: StrokeStyle(lineWidth: 5, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
                VStack(spacing: 1) {
                    Image(systemName: icon)
                        .font(.system(size: 10))
                        .foregroundStyle(.secondary)
                    Text(fmt(percent))
                        .font(.caption.weight(.bold).monospacedDigit())
                }
            }
            .frame(width: 56, height: 56)
            Text(title)
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    private func pill(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.system(size: 10, weight: .medium))
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(color.opacity(0.18), in: Capsule())
            .foregroundStyle(color)
    }

    private func color(for percent: Int?) -> Color {
        guard let percent else { return .secondary }
        if percent <= 20 { return .red }
        if percent <= 40 { return .orange }
        return .green
    }

    private func fmt(_ percent: Int?) -> String {
        percent.map { "\($0)%" } ?? "--"
    }
}

private extension View {
    @ViewBuilder
    func widgetBackground() -> some View {
        if #available(iOS 17.0, *) {
            containerBackground(.fill.tertiary, for: .widget)
        } else {
            padding()
                .background(Color(uiColor: .systemBackground))
        }
    }
}

@main
struct BudsWidgetBundle: WidgetBundle {
    var body: some Widget {
        BudsBatteryWidget()
    }
}

struct BudsBatteryWidget: Widget {
    let kind = "BudsBatteryWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: BudsTimelineProvider()) { entry in
            BudsWidgetView(entry: entry)
        }
        .configurationDisplayName("Galaxy Buds")
        .description("Shows Left, Right, and Case battery from the latest BLE beacon.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}
