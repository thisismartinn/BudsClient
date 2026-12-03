import Foundation
import Security

/// Latest Galaxy Buds status, shared between the app and its widget.
struct BudsSnapshot: Codable, Equatable {
    var deviceName: String
    var leftBattery: Int?
    var rightBattery: Int?
    var caseBattery: Int?
    var isCaseClosed: Bool
    var openCount: Int?
    var signal: Int?
    var updatedAt: Date

    static let placeholder = BudsSnapshot(
        deviceName: "Galaxy Buds2 Pro", leftBattery: 100, rightBattery: 100, caseBattery: 64,
        isCaseClosed: false, openCount: 14, signal: -58, updatedAt: Date())
}

/// Stores the snapshot in a shared Keychain access group. This works with a free Personal Team,
/// which can't use App Groups.
enum SharedBudsStore {
    private static let service = "com.example.budsclient.snapshot"
    private static let account = "latest"

    static func save(_ snapshot: BudsSnapshot) {
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        let status = SecItemUpdate(query as CFDictionary, [kSecValueData as String: data] as CFDictionary)
        if status == errSecItemNotFound {
            var add = query
            add[kSecValueData as String] = data
            add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
            SecItemAdd(add as CFDictionary, nil)
        }
    }

    static func load() -> BudsSnapshot? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(BudsSnapshot.self, from: data)
    }
}
