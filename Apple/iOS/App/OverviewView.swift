import SwiftUI

struct OverviewView: View {
    @EnvironmentObject private var status: BudsStatus

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 0) {
                    BudsArtwork(deviceName: status.deviceName, colorId: status.snapshot?.colorId).padding(.top, 8)

                    Text(status.deviceName)
                        .font(.largeTitle.bold()).multilineTextAlignment(.center)
                        .padding(.top, 14)
                    subtitle.font(.subheadline).foregroundStyle(.secondary).padding(.top, 2)

                    if let snap = status.snapshot {
                        BatteryLines(snapshot: snap).padding(.top, 26)
                    }

                    cards.padding(.top, 34)
                }
                .padding(.horizontal, 16).padding(.bottom, 24)
            }
            .background(Color.budsBackground)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    NavigationLink { DetailsView() } label: { Image(systemName: "info.circle") }
                        .accessibilityLabel("Details")
                }
            }
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    @ViewBuilder private var subtitle: some View {
        if !status.scanner.isAuthorized {
            Text("Bluetooth access is off. Turn it on in Settings.")
        } else if !status.scanner.isPoweredOn {
            Text("Bluetooth is off")
        } else if let snap = status.snapshot {
            TimelineView(.periodic(from: .now, by: 15)) { _ in
                Text(Self.updated(snap.updatedAt))
            }
        } else {
            Text("Looking for your Buds. Open the case lid.")
        }
    }

    static func updated(_ date: Date) -> String {
        let s = Date().timeIntervalSince(date)
        if s < 20 { return "Updated just now" }
        return "Updated " + date.formatted(.relative(presentation: .numeric, unitsStyle: .wide))
    }

    private var cards: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                card(title: "Case lid", detail: status.snapshot.map { $0.isCaseClosed ? "Closed" : "Open" } ?? "—") {
                    Image(systemName: "earbuds.case").font(.title2).foregroundStyle(.secondary)
                }
                card(title: "Audio output", detail: status.route.outputName ?? "—") {
                    RoutePicker().frame(width: 44, height: 44).padding(-8)
                }
            }
            VStack(alignment: .leading, spacing: 4) {
                Text("Battery updates").font(.headline)
                Text("Updates while this app is open. Widgets show the last reading.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Color.budsCard, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
    }

    private func card<Icon: View>(title: String, detail: String, @ViewBuilder icon: () -> Icon) -> some View {
        VStack(alignment: .leading) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline)
                Text(detail).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            icon()
        }
        .frame(maxWidth: .infinity, minHeight: 92, alignment: .topLeading)
        .padding(16)
        .background(Color.budsCard, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}
