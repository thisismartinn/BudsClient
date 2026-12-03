import SwiftUI

struct DetailsView: View {
    @EnvironmentObject private var status: BudsStatus

    var body: some View {
        List {
            Section {
                row("Name", status.deviceName)
                row("Signal", status.snapshot?.signal.map { "\($0) dBm" } ?? "—")
                row("Last updated", status.snapshot.map { $0.updatedAt.formatted(date: .omitted, time: .standard) } ?? "—")
                row("Case lid", status.snapshot.map { $0.isCaseClosed ? "Closed" : "Open" } ?? "—")
                row("Times opened", status.snapshot?.openCount.map(String.init) ?? "—")
            }
            Section {
                Toggle("Swap left and right", isOn: $status.swapLR)
            } footer: {
                Text("Turn this on if the left and right batteries look the wrong way round.")
            }
            Section {
                Text("Battery and case details come from the Bluetooth signal your Buds send out. Noise control and other settings aren't available on iPhone. Use the Mac or Android app for those.")
                    .font(.footnote).foregroundStyle(.secondary)
                    .listRowBackground(Color.clear)
            }
        }
        .navigationTitle("Details")
    }

    private func row(_ title: String, _ value: String) -> some View {
        LabeledContent(title, value: value).monospacedDigit()
    }
}
