import SwiftUI

enum SidebarItem: String, CaseIterable, Identifiable {
    case overview = "Overview", sound = "Sound", touch = "Touch controls", find = "Find my Buds", device = "Device"
    var id: String { rawValue }
    var symbol: String {
        switch self {
        case .overview: return "house"
        case .sound: return "speaker.wave.2"
        case .touch: return "hand.tap"
        case .find: return "dot.radiowaves.left.and.right"
        case .device: return "earbuds"
        }
    }
}

struct MacRootView: View {
    @ObservedObject var connection: BudsConnection
    @SceneStorage("sidebarSelection") private var selection = SidebarItem.overview.rawValue

    private var item: SidebarItem { SidebarItem(rawValue: selection) ?? .overview }

    var body: some View {
        NavigationSplitView {
            List(SidebarItem.allCases, selection: Binding(
                get: { Optional(item) }, set: { selection = ($0 ?? .overview).rawValue })) { item in
                Label(item.rawValue, systemImage: item.symbol).tag(item)
            }
            .navigationSplitViewColumnWidth(min: 180, ideal: 200, max: 260)
        } detail: {
            switch item {
            case .overview: MacOverviewView(connection: connection)
            case .sound: SoundPage(connection: connection)
            case .touch: TouchPage(connection: connection)
            case .find: FindPage(connection: connection)
            case .device: DevicePage(connection: connection)
            }
        }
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
}
