import UIKit
import WebKit

/// Answers calls from our own pages. Page frames and other origins are ignored.
class PageController: UIViewController, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
    var web: WKWebView!
    func call(_ method: String, _ p: [String: Any]) async throws -> Any? { throw Oops("Not available here") }

    func build(box: Store.Box?, own: Bool, store: WKWebsiteDataStore) {
        let c = WKWebViewConfiguration(); c.websiteDataStore = store; c.setURLSchemeHandler(Files(box: box), forURLScheme: "dabba")
        c.allowsInlineMediaPlayback = true; c.mediaTypesRequiringUserActionForPlayback = []
        if own { c.userContentController.add(Weak(self), name: "dabba") }
        web = WKWebView(frame: view.bounds, configuration: c); web.navigationDelegate = self; web.uiDelegate = self; web.allowsBackForwardNavigationGestures = !own; web.isOpaque = false; web.backgroundColor = .clear
        web.scrollView.contentInsetAdjustmentBehavior = own ? .never : .automatic; if own { web.scrollView.bounces = false }
        web.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(web)
        NSLayoutConstraint.activate([web.leadingAnchor.constraint(equalTo: view.leadingAnchor), web.trailingAnchor.constraint(equalTo: view.trailingAnchor), web.topAnchor.constraint(equalTo: view.topAnchor), web.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor)])
        view.keyboardLayoutGuide.usesBottomSafeArea = false
    }
    func userContentController(_ u: WKUserContentController, didReceive m: WKScriptMessage) {
        guard m.frameInfo.isMainFrame, m.frameInfo.securityOrigin.protocol == "dabba", m.frameInfo.securityOrigin.host == "core", let s = m.body as? String, let q = try? JSONSerialization.jsonObject(with: Data(s.utf8)) as? [String: Any], let id = q["id"], let method = q["method"] as? String else { return }
        Task { @MainActor in
            var r: [String: Any] = ["id": id]
            do { r["result"] = try await call(method, q["params"] as? [String: Any] ?? [:]) ?? NSNull() } catch { r["error"] = error.localizedDescription }
            guard let d = try? JSONSerialization.data(withJSONObject: r) else { return }
            _ = try? await web.callAsyncJavaScript("window.__dabbaReply(JSON.parse(m)); return true", arguments: ["m": String(decoding: d, as: UTF8.self)], in: nil, contentWorld: .page)
        }
    }
    // JavaScript alert, confirm and prompt
    func webView(_ w: WKWebView, runJavaScriptAlertPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping () -> Void) { let a = UIAlertController(title: nil, message: m, preferredStyle: .alert); a.addAction(.init(title: "OK", style: .default) { _ in done() }); present(a, animated: true) }
    func webView(_ w: WKWebView, runJavaScriptConfirmPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping (Bool) -> Void) { let a = UIAlertController(title: nil, message: m, preferredStyle: .alert); a.addAction(.init(title: "Cancel", style: .cancel) { _ in done(false) }); a.addAction(.init(title: "OK", style: .default) { _ in done(true) }); present(a, animated: true) }
    func webView(_ w: WKWebView, runJavaScriptTextInputPanelWithPrompt m: String, defaultText t: String?, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping (String?) -> Void) { let a = UIAlertController(title: nil, message: m, preferredStyle: .alert); a.addTextField { $0.text = t }; a.addAction(.init(title: "Cancel", style: .cancel) { _ in done(nil) }); a.addAction(.init(title: "OK", style: .default) { _ in done(a.textFields?.first?.text) }); present(a, animated: true) }

    private final class Weak: NSObject, WKScriptMessageHandler { weak var to: PageController?; init(_ t: PageController) { to = t }; func userContentController(_ u: WKUserContentController, didReceive m: WKScriptMessage) { to?.userContentController(u, didReceive: m) } }
}
