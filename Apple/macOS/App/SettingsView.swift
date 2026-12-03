import SwiftUI

struct SettingsView: View {
    @AppStorage("autoConnect") private var autoConnect = true
    @AppStorage("showMenuBarItem") private var showMenuBarItem = true

    var body: some View {
        Form {
            Section {
                Toggle("Connect to my Buds when the app opens", isOn: $autoConnect)
                Toggle("Show in the menu bar", isOn: $showMenuBarItem)
            } footer: {
                Text("Buds Client can only talk to Buds that are paired with this Mac. Close other Galaxy Buds apps first, because only one app can control them at a time.")
            }
        }
        .formStyle(.grouped)
        .frame(width: 440, height: 220)
    }
}
