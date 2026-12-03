import SwiftUI

struct NoiseControlCard: View {
    @ObservedObject var connection: BudsConnection

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Noise control").font(.headline)
            HStack(spacing: 12) {
                ForEach(NoiseControlMode.allCases) { mode in
                    let selected = connection.status.noiseControl == mode
                    Button { connection.setNoiseControl(mode) } label: {
                        VStack(spacing: 6) {
                            Image(systemName: mode.symbol).font(.title3).frame(width: 40, height: 40)
                                .background(selected ? Color.primary : Color.budsTrack, in: Circle())
                                .foregroundStyle(selected ? Color.budsCard : Color.primary)
                            Text(mode.title).font(.caption).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
        .padding(16)
        .frame(maxWidth: 420, alignment: .leading)
        .background(Color.budsCard, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
