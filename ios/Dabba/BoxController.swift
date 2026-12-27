import UIKit
import WebKit

/// One open box, with browser storage no other box shares.
final class BoxController: PageController {
    var closed: (() -> Void)?; private let box: Store.Box, id: String, type: String; private var relay: Relay?
    private var own: Bool { type != "web" && type != "site" }; private var net: Bool { type == "site" || box["net"] as? Bool == true }
    init(_ b: Store.Box) { box = b; id = b["id"] as? String ?? ""; type = b["type"] as? String ?? ""; super.init(nibName: nil, bundle: nil) }
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad(); let c: (CGFloat, CGFloat, CGFloat) = ["site": (109, 58, 136), "web": (31, 78, 158), "code": (244, 174, 11), "linux": (28, 122, 76)][type] ?? (193, 57, 43); view.backgroundColor = UIColor(red: c.0 / 255, green: c.1 / 255, blue: c.2 / 255, alpha: 1)
        build(box: box, own: own, store: WKWebsiteDataStore(forIdentifier: Store.storage(id)))
        if !own { let b = UIButton(type: .close, primaryAction: UIAction { [weak self] _ in self?.leave() }); b.accessibilityLabel = "Close box"; b.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(b); NSLayoutConstraint.activate([b.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -10), b.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -10), b.widthAnchor.constraint(equalToConstant: 44), b.heightAnchor.constraint(equalToConstant: 44)]) }
        if net || own { start() } else {
            // Offline web apps: block every outside request before the page loads.
            let rules = #"[{"trigger":{"url-filter":"^(https?|wss?)://"},"action":{"type":"block"}}]"#
            WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "offline", encodedContentRuleList: rules) { [weak self] l, _ in if let l { self?.web.configuration.userContentController.add(l) }; self?.start() }
        }
    }
    private func start() {
        let u = own ? "dabba://core/\(type).html" : type == "web" ? "dabba://app/" + ((box["entry"] as? String ?? "index.html").addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? "index.html") : box["url"] as? String ?? "about:blank"
        if let url = URL(string: u) { web.load(URLRequest(url: url)) }
    }
    private func leave() { relay?.stop(); relay = nil; dismiss(animated: true) { [closed] in closed?() } }

    override func call(_ m: String, _ p: [String: Any]) async throws -> Any? {
        let src = try Store.dir(id).appendingPathComponent("source.txt")
        switch m {
        case "box": return box
        case "read": return (try? String(contentsOf: src, encoding: .utf8)) ?? ""
        case "write": try (p["text"] as? String ?? "").write(to: src, atomically: true, encoding: .utf8); return nil
        case "relay": guard net else { throw Oops("Internet is off for this box") }; if relay == nil { relay = try await Relay.start(lan: box["lan"] as? Bool ?? false) }; return ["url": relay!.url]
        case "saveFile":
            guard let d = Data(base64Encoded: p["data"] as? String ?? "") else { throw Oops("That file could not be saved") }
            let n = ((p["name"] as? String ?? "file") as NSString).lastPathComponent, f = FileManager.default.temporaryDirectory.appendingPathComponent(n.isEmpty ? "file" : n); try d.write(to: f); present(UIDocumentPickerViewController(forExporting: [f], asCopy: true), animated: true); return false
        case "exit": leave(); return nil
        default: throw Oops("Not available here")
        }
    }
    func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction) async -> WKNavigationActionPolicy {
        guard let u = a.request.url, let s = u.scheme?.lowercased() else { return .cancel }
        if own { return a.targetFrame?.isMainFrame == true && u.host != "core" ? .cancel : .allow }
        if ["http", "https", "about", "blob", "data"].contains(s) || (s == "dabba" && u.host == "app") { if a.targetFrame == nil { w.load(a.request); return .cancel }; return .allow }
        if a.navigationType == .linkActivated, s != "dabba" { let v = UIAlertController(title: nil, message: "Leave the box and open this link in another app?", preferredStyle: .alert); v.addAction(.init(title: "Stay", style: .cancel)); v.addAction(.init(title: "Open", style: .default) { _ in UIApplication.shared.open(u) }); present(v, animated: true) }
        return .cancel
    }
    func webView(_ w: WKWebView, requestMediaCapturePermissionFor o: WKSecurityOrigin, initiatedByFrame f: WKFrameInfo, type t: WKMediaCaptureType) async -> WKPermissionDecision {
        let cam = box["cam"] as? Bool ?? false, mic = box["mic"] as? Bool ?? false; let ok = t == .camera ? cam : t == .microphone ? mic : cam && mic; return ok && !own ? .grant : .deny
    }
    func webViewWebContentProcessDidTerminate(_ w: WKWebView) { let a = UIAlertController(title: "This box ran out of memory", message: "It goes back to the last time it was saved.", preferredStyle: .alert); a.addAction(.init(title: "Reopen", style: .default) { _ in w.reload() }); a.addAction(.init(title: "Close", style: .cancel) { [weak self] _ in self?.leave() }); present(a, animated: true) }
}
