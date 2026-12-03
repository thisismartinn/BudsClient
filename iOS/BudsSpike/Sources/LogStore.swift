import Foundation

/// Shared in-memory log. Every probe writes here so results can be exported from the Log tab.
final class LogStore: ObservableObject {
    static let shared = LogStore()

    @Published private(set) var lines: [String] = []

    private let formatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss.SSS"
        return f
    }()

    func add(_ tag: String, _ message: String) {
        let line = "\(formatter.string(from: Date())) [\(tag)] \(message)"
        let append = {
            self.lines.append(line)
            if self.lines.count > 3000 { self.lines.removeFirst(self.lines.count - 3000) }
        }
        if Thread.isMainThread { append() } else { DispatchQueue.main.async(execute: append) }
    }

    func clear() { lines.removeAll() }

    var text: String { lines.joined(separator: "\n") }
}

extension Data {
    var hex: String { map { String(format: "%02x", $0) }.joined() }
}
