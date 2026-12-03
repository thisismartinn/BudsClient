import SwiftUI

/// One thin battery line with a "L 100%" style label.
struct BatteryLine: View {
    let letter: String
    let spoken: String
    let percent: Int?
    var barWidth: CGFloat? = 96
    var font: Font = .subheadline

    private var isLow: Bool { (percent ?? 100) <= budsLowBatteryThreshold && percent != nil }

    var body: some View {
        VStack(spacing: 8) {
            Capsule().fill(Color.budsTrack)
                .frame(width: barWidth, height: 4)
                .overlay(alignment: .leading) {
                    GeometryReader { geo in
                        Capsule().fill(Color.primary)
                            .frame(width: geo.size.width * CGFloat(min(max(percent ?? 0, 0), 100)) / 100)
                    }
                }
            Text("\(letter) \(BudsText.percent(percent))\(isLow ? " · Low" : "")")
                .font(font).monospacedDigit()
                .lineLimit(1).minimumScaleFactor(0.8)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
        .accessibilityValue(percent.map { "\($0) percent\(isLow ? ", low" : "")" } ?? "unavailable")
    }
}

/// `L 100% · C 64% · R 100%` as three lines.
struct BatteryLines: View {
    let snapshot: BudsSnapshot
    var body: some View {
        HStack(spacing: 14) {
            BatteryLine(letter: "L", spoken: "Left earbud", percent: snapshot.leftBattery)
            BatteryLine(letter: "C", spoken: "Case", percent: snapshot.caseBattery)
            BatteryLine(letter: "R", spoken: "Right earbud", percent: snapshot.rightBattery)
        }
    }
}
