import Foundation
import Security

/// Snapshot of the latest Galaxy Buds status shared between the main app and the WidgetKit extension.
struct BudsSnapshot: Codable, Equatable {
    var deviceName: String
    var leftBattery: Int?
    var rightBattery: Int?
    var caseBattery: Int?
    var isCaseClosed: Bool
    var audioProfile: String?
    var updatedAt: Date

    static let placeholder = BudsSnapshot(
        deviceName: "Buds2 Pro",
        leftBattery: 95,
        rightBattery: 92,
        caseBattery: 88,
        isCaseClosed: false,
        audioProfile: "A2DP",
        updatedAt: Date()
    )
}

/// Persists `BudsSnapshot` in the shared Keychain access group so the main app and WidgetKit
/// extension can share state even when signed with a free Personal Team (no App Groups required).
enum SharedBudsStore {
    private static let service = "com.example.budsspike.snapshot"
    private static let account = "latest"

    static func save(_ snapshot: BudsSnapshot) {
        guard let data = try? JSONEncoder().encode(snapshot) else { return }

        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock,
        ]

        let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var addQuery = query
            addQuery[kSecValueData as String] = data
            addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
            SecItemAdd(addQuery as CFDictionary, nil)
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
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(BudsSnapshot.self, from: data)
    }
}
