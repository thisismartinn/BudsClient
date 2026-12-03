import SwiftUI

/// Colors and small helpers shared by the iPhone app, the Mac app and the widgets.
extension Color {
    static var budsBackground: Color {
        #if os(macOS)
        Color(nsColor: .windowBackgroundColor)
        #else
        Color(uiColor: .systemGroupedBackground)
        #endif
    }

    static var budsCard: Color {
        #if os(macOS)
        Color(nsColor: .controlBackgroundColor)
        #else
        Color(uiColor: .secondarySystemGroupedBackground)
        #endif
    }

    static let budsTrack = Color.primary.opacity(0.14)
}

/// Batteries at or below this level are labelled "Low" (in text, not only in color).
let budsLowBatteryThreshold = 20

enum BudsText {
    static func percent(_ value: Int?) -> String { value.map { "\($0)%" } ?? "—" }
}
