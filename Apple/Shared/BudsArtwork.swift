import SwiftUI

/// Picks the left/right bud renders (from the asset catalog) for a device name.
/// Image sets are named `<Model><Color>-left` / `-right`, see `Tools/make-assets.sh`.
enum BudsModel {
    private static let defaults: [(match: String, key: String)] = [
        ("buds4pro", "Buds4ProWhite"), ("buds3pro", "Buds3ProWhite"), ("buds3fe", "Buds3FeWhite"),
        ("buds2pro", "Buds2ProWhite"), ("buds4", "Buds4White"), ("buds3", "Buds3White"),
        ("buds2", "Buds2White"), ("budsfe", "BudsFeWhite"), ("budscore", "BudsCoreWhite"),
        ("budspro", "BudsProWhite"), ("budsplus", "BudsPlusWhite"), ("budslive", "BudsLiveWhite"),
    ]

    static func artworkKey(forName name: String) -> String {
        let n = name.lowercased().replacingOccurrences(of: "galaxy", with: "")
            .filter { $0.isLetter || $0.isNumber }
        return defaults.first { n.contains($0.match) }?.key ?? "Buds2ProWhite"
    }
}

struct BudsArtwork: View {
    let deviceName: String
    var height: CGFloat = 116

    var body: some View {
        let key = BudsModel.artworkKey(forName: deviceName)
        HStack(spacing: 0) {
            Image("\(key)-left").resizable().scaledToFit()
            Image("\(key)-right").resizable().scaledToFit()
        }
        .frame(height: height)
        .accessibilityHidden(true)
    }
}
