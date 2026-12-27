import UIKit
import WebKit
import UniformTypeIdentifiers

/// The stack of boxes.
final class HomeController: PageController, UIDocumentPickerDelegate {
    private var picked: CheckedContinuation<URL?, Never>?
    private static let code = ["py": "python", "js": "javascript", "sh": "shell", "c": "c", "cpp": "cpp", "cc": "cpp", "mjs": "node", "lua": "lua", "rb": "ruby", "php": "php", "pl": "perl"]

    override func viewDidLoad() {
        super.viewDidLoad(); view.backgroundColor = UIColor { $0.userInterfaceStyle == .dark ? UIColor(red: 0.075, green: 0.11, blue: 0.133, alpha: 1) : UIColor(red: 0.933, green: 0.953, blue: 0.957, alpha: 1) }
        build(box: nil, own: true, store: .default()); web.load(URLRequest(url: URL(string: "dabba://core/home.html")!))
    }
    override func call(_ m: String, _ p: [String: Any]) async throws -> Any? {
        let id = p["id"] as? String ?? ""
        switch m {
        case "host": return ["os": "ios", "apps": false] as [String: Any]
        case "list": return Store.list()
        case "create":
            guard let t = p["type"] as? String, ["linux", "code", "site"].contains(t) else { throw Oops("Unknown kind of box") }
            var b = p; let src = b.removeValue(forKey: "source") as? String, new = Store.newId(); b["id"] = new; let d = try Store.dir(new); try FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
            if let s = src { try s.write(to: d.appendingPathComponent("source.txt"), atomically: true, encoding: .utf8) }; return try Store.add(b)
        case "update": try Store.patch(id, p); return nil
        case "size": let d = try Store.dir(id); return await Task.detached { Store.size(d) }.value
        case "remove": try Store.drop(id); try? await WKWebsiteDataStore.remove(forIdentifier: Store.storage(id)); return nil
        case "open": let b = try Store.get(id); try Store.patch(id, [:], top: true); let c = BoxController(b); c.modalPresentationStyle = .fullScreen; c.closed = { [weak self] in self?.web.reload() }; present(c, animated: true); return nil
        case "import":
            let v = UIDocumentPickerViewController(forOpeningContentTypes: [.item], asCopy: true); v.delegate = self
            guard let u = await withCheckedContinuation({ (k: CheckedContinuation<URL?, Never>) in picked = k; present(v, animated: true) }) else { return nil }
            return try await Task.detached { try HomeController.bring(u) }.value
        default: throw Oops("Not available here")
        }
    }
    func documentPicker(_ c: UIDocumentPickerViewController, didPickDocumentsAt u: [URL]) { picked?.resume(returning: u.first); picked = nil }
    func documentPickerWasCancelled(_ c: UIDocumentPickerViewController) { picked?.resume(returning: nil); picked = nil }

    nonisolated private static func bring(_ u: URL) throws -> Store.Box {
        defer { try? FileManager.default.removeItem(at: u) }
        let ext = u.pathExtension.lowercased(), id = Store.newId(), d = try Store.dir(id), fm = FileManager.default
        if ["apk", "apks", "xapk", "apkm"].contains(ext) { throw Oops("iPhones can't run Android apps. Apple doesn't allow any app to do it.") }
        if ["exe", "msi", "bat"].contains(ext) { throw Oops("Windows programs need Windows. Add a Windows ISO or IMG disk as a box, then run the program in there.") }
        var b: Store.Box = ["id": id, "name": String(u.deletingPathExtension().lastPathComponent.prefix(40)), "net": true]; try fm.createDirectory(at: d, withIntermediateDirectories: true)
        do {
            switch ext {
            case "zip": b["type"] = "web"; b["entry"] = try Zip.unpack(u, to: d.appendingPathComponent("files"))
            case "html", "htm": let f = d.appendingPathComponent("files"); try fm.createDirectory(at: f, withIntermediateDirectories: true); try fm.copyItem(at: u, to: f.appendingPathComponent("index.html")); b["type"] = "web"; b["entry"] = "index.html"
            case "iso", "img", "ima", "vfd": let f = d.appendingPathComponent("disk." + ext); try fm.copyItem(at: u, to: f); b["type"] = "disk"; b["file"] = f.lastPathComponent; b["size"] = try f.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0; b["net"] = false
            default:
                guard let l = code[ext] else { throw Oops("Dabba can't run .\(ext) files on their own. Bring it into a Linux box from that box's menu instead.") }
                try fm.copyItem(at: u, to: d.appendingPathComponent("source.txt")); b["type"] = "code"; b["lang"] = l
            }
            return try Store.add(b)
        } catch { try? fm.removeItem(at: d); throw error }
    }
}
