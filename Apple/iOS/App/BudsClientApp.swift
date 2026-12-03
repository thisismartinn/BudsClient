import SwiftUI

@main
struct BudsClientApp: App {
    @StateObject private var status = BudsStatus()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            OverviewView()
                .environmentObject(status)
                .onAppear { status.scanner.start() }
                .onChange(of: phase) { p in
                    if p == .active { status.scanner.start(); status.route.refresh() }
                    else if p == .background { status.scanner.stop() }
                }
        }
    }
}
