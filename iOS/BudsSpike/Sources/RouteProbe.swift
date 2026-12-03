import AVFoundation
import AVKit
import SwiftUI

struct PortInfo: Identifiable {
    let id = UUID()
    let name: String
    let type: String
    let uid: String
    let channels: Int

    init(_ port: AVAudioSessionPortDescription) {
        name = port.portName
        type = port.portType.rawValue
        uid = port.uid
        channels = port.channels?.count ?? 0
    }
}

/// Probe 1: what does iOS tell an app about the connected audio route?
final class RouteProbe: ObservableObject {
    enum Mode: String, CaseIterable, Identifiable {
        case playback = "Playback (A2DP)"
        case call = "Play & record (HFP)"
        var id: String { rawValue }
    }

    @Published var mode: Mode = .playback {
        didSet { apply() }
    }
    @Published var outputs: [PortInfo] = []
    @Published var inputs: [PortInfo] = []
    @Published var available: [PortInfo] = []

    private var token: NSObjectProtocol?

    init() {
        apply()
        token = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main
        ) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            let reason = raw.flatMap(AVAudioSession.RouteChangeReason.init(rawValue:))
            LogStore.shared.add("route", "change: \(reason.map(Self.describe) ?? "unknown")")
            self?.refresh()
        }
    }

    deinit {
        if let token { NotificationCenter.default.removeObserver(token) }
    }

    private func apply() {
        let session = AVAudioSession.sharedInstance()
        do {
            switch mode {
            case .playback:
                try session.setCategory(.playback, mode: .default, options: [])
            case .call:
                try session.setCategory(.playAndRecord, mode: .default,
                                        options: [.allowBluetooth, .allowBluetoothA2DP])
            }
            try session.setActive(true)
            LogStore.shared.add("route", "session mode: \(mode.rawValue)")
        } catch {
            LogStore.shared.add("route", "session error: \(error.localizedDescription)")
        }
        refresh()
    }

    func refresh() {
        let session = AVAudioSession.sharedInstance()
        outputs = session.currentRoute.outputs.map(PortInfo.init)
        inputs = session.currentRoute.inputs.map(PortInfo.init)
        available = (session.availableInputs ?? []).map(PortInfo.init)
        for p in outputs { LogStore.shared.add("route", "output: \(p.name) | \(p.type) | uid \(p.uid) | ch \(p.channels)") }
        for p in inputs { LogStore.shared.add("route", "input: \(p.name) | \(p.type) | uid \(p.uid)") }
        for p in available { LogStore.shared.add("route", "available input: \(p.name) | \(p.type)") }
    }

    private static func describe(_ r: AVAudioSession.RouteChangeReason) -> String {
        switch r {
        case .newDeviceAvailable: return "newDeviceAvailable"
        case .oldDeviceUnavailable: return "oldDeviceUnavailable"
        case .categoryChange: return "categoryChange"
        case .override: return "override"
        case .wakeFromSleep: return "wakeFromSleep"
        case .noSuitableRouteForCategory: return "noSuitableRouteForCategory"
        case .routeConfigurationChange: return "routeConfigurationChange"
        case .unknown: return "unknown"
        @unknown default: return "other(\(r.rawValue))"
        }
    }
}

/// System route picker button (the only supported way to let the user switch output).
struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.prioritizesVideoDevices = false
        return view
    }
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}
