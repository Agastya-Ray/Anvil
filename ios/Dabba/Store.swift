import Foundation

struct Oops: LocalizedError { let text: String; init(_ t: String) { text = t }; var errorDescription: String? { text } }

/// The list of boxes, and each box's folder.
enum Store {
    typealias Box = [String: Any]
    static let root: URL = {
        var u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("boxes")
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        var v = URLResourceValues(); v.isExcludedFromBackup = true; try? u.setResourceValues(v)
        return u
    }()
    private static var index: URL { root.appendingPathComponent("boxes.json") }
    static func dir(_ id: String) throws -> URL {
        guard id.range(of: "^b[0-9a-f]{12}$", options: .regularExpression) != nil else { throw Oops("Unknown box") }
        return root.appendingPathComponent(id)
    }
    static func list() -> [Box] { (try? Data(contentsOf: index)).flatMap { try? JSONSerialization.jsonObject(with: $0) as? [Box] } ?? [] }
    static func save(_ l: [Box]) throws { try JSONSerialization.data(withJSONObject: l).write(to: index, options: .atomic) }
    static func get(_ id: String) throws -> Box { guard let b = list().first(where: { $0["id"] as? String == id }) else { throw Oops("This box was deleted") }; return b }
    static func newId() -> String { "b" + (0..<6).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined() }
    @discardableResult static func add(_ b: Box) throws -> Box { try save([b] + list()); return b }
    static func patch(_ id: String, _ p: Box, top: Bool = false) throws {
        var l = list(); guard let i = l.firstIndex(where: { $0["id"] as? String == id }) else { throw Oops("This box was deleted") }
        for (k, v) in p where !["id", "type", "file"].contains(k) { l[i][k] = v }
        if top { l.insert(l.remove(at: i), at: 0) }
        try save(l)
    }
    static func drop(_ id: String) throws { try save(list().filter { $0["id"] as? String != id }); try? FileManager.default.removeItem(at: dir(id)) }
    static func size(_ u: URL) -> Int {
        guard let e = FileManager.default.enumerator(at: u, includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var n = 0; for case let f as URL in e { n += (try? f.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0 }; return n
    }
    /// Browser storage identity for a box. Same box, same storage; no other box can reach it.
    static func storage(_ id: String) -> UUID { UUID(uuidString: "DABBA000-0000-4000-8000-" + id.dropFirst().uppercased())! }
}
