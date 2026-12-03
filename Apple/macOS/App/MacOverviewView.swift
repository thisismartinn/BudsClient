import SwiftUI

/// Mac overview, same look as the iPhone app. Controls (noise control and so on) come with the RFCOMM client.
struct MacOverviewView: View {
    let snapshot: BudsSnapshot

    var body: some View {
        VStack(spacing: 0) {
            BudsArtwork(deviceName: snapshot.deviceName, height: 96).padding(.top, 24)
            Text(snapshot.deviceName).font(.largeTitle.bold()).padding(.top, 12)
            Text("Connected").font(.subheadline).foregroundStyle(.secondary).padding(.top, 2)
            BatteryLines(snapshot: snapshot).padding(.top, 24)
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.budsBackground)
    }
}
