import SwiftUI
#if os(macOS)
import AppKit
#else
import UIKit
#endif

/// Picks the left/right bud renders (from the asset catalog) for a device name.
/// Image sets are named `<Model><Color>-left` / `-right`, see `Tools/make-assets.sh`.
enum BudsModel {
    private static let defaults: [(match: String, key: String)] = [
        ("buds4pro", "Buds4ProWhite"), ("buds3pro", "Buds3ProWhite"), ("buds3fe", "Buds3FeWhite"),
        ("buds2pro", "Buds2ProWhite"), ("buds4", "Buds4White"), ("buds3", "Buds3White"),
        ("buds2", "Buds2White"), ("budsfe", "BudsFeWhite"), ("budscore", "BudsCoreWhite"),
        ("budspro", "BudsProWhite"), ("budsplus", "BudsPlusWhite"), ("budslive", "BudsLiveWhite"),
    ]

    /// Prefers the colour the Buds report, when we have artwork for it.
    static func artworkKey(forName name: String, colorId: Int? = nil) -> String {
        if let colorId, let key = BudsColors.names[colorId], hasArtwork(key) { return key }
        return artworkKey(forName: name)
    }

    private static func hasArtwork(_ key: String) -> Bool {
        #if os(macOS)
        return NSImage(named: "\(key)-left") != nil
        #else
        return UIImage(named: "\(key)-left") != nil
        #endif
    }

    static func artworkKey(forName name: String) -> String {
        let n = name.lowercased().replacingOccurrences(of: "galaxy", with: "")
            .filter { $0.isLetter || $0.isNumber }
        return defaults.first { n.contains($0.match) }?.key ?? "Buds2ProWhite"
    }
}

struct BudsArtwork: View {
    let deviceName: String
    var colorId: Int? = nil
    var height: CGFloat = 116

    var body: some View {
        let key = BudsModel.artworkKey(forName: deviceName, colorId: colorId)
        HStack(spacing: 0) {
            Image("\(key)-left").resizable().scaledToFit()
            Image("\(key)-right").resizable().scaledToFit()
        }
        .frame(height: height)
        .accessibilityHidden(true)
    }
}
