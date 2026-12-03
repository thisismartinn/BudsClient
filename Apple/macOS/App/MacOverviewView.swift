import SwiftUI

/// Mac overview, same look as the iPhone app plus the controls iOS can't offer.
struct MacOverviewView: View {
    @ObservedObject var connection: BudsConnection

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                BudsArtwork(deviceName: connection.deviceName, height: 96).padding(.top, 24)
                Text(connection.deviceName).font(.largeTitle.bold()).padding(.top, 12)
                subtitle.font(.subheadline).foregroundStyle(.secondary).padding(.top, 2)

                if connection.state == .connected {
                    BatteryLines(snapshot: connection.snapshot).padding(.top, 24)
                    noiseControl.padding(.top, 28)
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity)
        }
        .background(Color.budsBackground)
        .toolbar {
            ToolbarItem {
                if connection.state == .connected {
                    Button("Disconnect") { connection.disconnect() }
                } else {
                    Button("Connect") { connection.connect() }
                        .disabled(connection.state == .connecting || connection.state == .searching)
                }
            }
        }
    }

    @ViewBuilder private var subtitle: some View {
        switch connection.state {
        case .idle: Text("Not connected")
        case .searching, .connecting: Text("Connecting…")
        case .connected: Text("Connected")
        case .failed(let message): Text(message).multilineTextAlignment(.center)
        }
    }

    private var noiseControl: some View {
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
