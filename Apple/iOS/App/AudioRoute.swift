import AVFoundation
import AVKit
import SwiftUI

/// Reads the current audio output without changing the audio session, so other audio is not interrupted.
final class AudioRoute: ObservableObject {
    @Published private(set) var outputName: String?
    @Published private(set) var isBluetooth = false

    private var token: NSObjectProtocol?

    init() {
        refresh()
        token = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main
        ) { [weak self] _ in self?.refresh() }
    }

    deinit { if let token { NotificationCenter.default.removeObserver(token) } }

    func refresh() {
        let port = AVAudioSession.sharedInstance().currentRoute.outputs.first
        outputName = port?.portName
        let bt: [AVAudioSession.Port] = [.bluetoothA2DP, .bluetoothHFP, .bluetoothLE]
        isBluetooth = port.map { bt.contains($0.portType) } ?? false
    }
}

/// System route picker button, the supported way to let people switch audio output.
struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.prioritizesVideoDevices = false
        view.tintColor = .secondaryLabel
        view.activeTintColor = .label
        return view
    }
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}
