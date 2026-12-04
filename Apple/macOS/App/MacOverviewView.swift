import SwiftUI

/// Mac overview, same look as the iPhone app plus the controls iOS can't offer.
struct MacOverviewView: View {
    @ObservedObject var connection: BudsConnection

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                BudsArtwork(deviceName: connection.deviceName, colorId: connection.status.colorId, height: 96).padding(.top, 24)
                Text(connection.deviceName).font(.largeTitle.bold()).padding(.top, 12)
                ConnectionSubtitle(connection: connection).font(.subheadline).foregroundStyle(.secondary).padding(.top, 2)

                if connection.state == .connected {
                    BatteryLines(snapshot: connection.snapshot).padding(.top, 24)
                    NoiseControlCard(connection: connection).padding(.top, 28)
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity)
        }
        .background(Color.budsBackground)
        .navigationTitle("Overview")
    }
}

struct ConnectionSubtitle: View {
    @ObservedObject var connection: BudsConnection
    var body: some View {
        switch connection.state {
        case .idle: Text("Not connected")
        case .searching, .connecting: Text("Connecting…")
        case .connected: Text("Connected")
        case .failed(let message): Text(message).multilineTextAlignment(.center)
        }
    }
}
