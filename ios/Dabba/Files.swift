import Foundation
import WebKit
import UniformTypeIdentifiers

/// Serves the app's pages (dabba://core) and a box's own files (dabba://app).
final class Files: NSObject, WKURLSchemeHandler {
    static let csp = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:"
    private let box: Store.Box?; private let queue = DispatchQueue(label: "files", qos: .userInitiated, attributes: .concurrent)
    private var live = Set<ObjectIdentifier>() // main thread only
    init(box: Store.Box?) { self.box = box }

    func webView(_ w: WKWebView, start t: WKURLSchemeTask) {
        let key = ObjectIdentifier(t), url = t.request.url!; live.insert(key)
        queue.async { [self] in
            let r = Result { try load(url) }
            DispatchQueue.main.async { [self] in
                guard live.remove(key) != nil else { return }
                let (data, mime) = (try? r.get()) ?? (Data(), "text/plain"); var ok = true; if case .failure = r { ok = false }
                var h = ["Content-Type": mime, "Content-Length": String(data.count), "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff"]
                if box == nil || box?["net"] as? Bool != true { h["Content-Security-Policy"] = Files.csp }
                t.didReceive(HTTPURLResponse(url: url, statusCode: ok ? 200 : 404, httpVersion: "HTTP/1.1", headerFields: h)!); t.didReceive(data); t.didFinish()
            }
        }
    }
    func webView(_ w: WKWebView, stop t: WKURLSchemeTask) { live.remove(ObjectIdentifier(t)) }

    private func load(_ u: URL) throws -> (Data, String) {
        let path = u.path
        if u.host == "core" {
            if path.hasPrefix("/__disk/") { return (try disk(path), "application/octet-stream") }
            return try read(Bundle.main.resourceURL!.appendingPathComponent("core"), path)
        }
        guard u.host == "app", let id = box?["id"] as? String else { throw Oops("missing") }
        return try read(Store.dir(id).appendingPathComponent("files"), path)
    }
    private func read(_ root: URL, _ path: String) throws -> (Data, String) {
        let base = root.resolvingSymlinksInPath().standardizedFileURL; var f = base.appendingPathComponent(path).standardizedFileURL.resolvingSymlinksInPath()
        guard f.path == base.path || f.path.hasPrefix(base.path + "/") else { throw Oops("missing") }
        var isDir: ObjCBool = false; if FileManager.default.fileExists(atPath: f.path, isDirectory: &isDir), isDir.boolValue { f.appendPathComponent("index.html") }
        return (try Data(contentsOf: f, options: .mappedIfSafe), Files.mime(f.pathExtension.lowercased()))
    }
    private func disk(_ path: String) throws -> Data {
        guard let id = box?["id"] as? String, let name = box?["file"] as? String, path.hasPrefix("/__disk/\(id)/disk") else { throw Oops("missing") }
        let h = try FileHandle(forReadingFrom: Store.dir(id).appendingPathComponent(name)); defer { try? h.close() }
        let n = (path as NSString).lastPathComponent.split(whereSeparator: { "-.".contains($0) }) // disk-from-to.ext
        guard n.count == 4, let a = UInt64(n[1]), let b = UInt64(n[2]), b > a, b - a <= 16 << 20 else { return try h.readToEnd() ?? Data() }
        try h.seek(toOffset: a); return try h.read(upToCount: Int(b - a)) ?? Data()
    }
    static func mime(_ e: String) -> String {
        let known = ["html": "text/html; charset=utf-8", "htm": "text/html; charset=utf-8", "js": "text/javascript; charset=utf-8", "mjs": "text/javascript; charset=utf-8", "css": "text/css; charset=utf-8", "json": "application/json", "wasm": "application/wasm", "svg": "image/svg+xml", "woff2": "font/woff2", "webmanifest": "application/manifest+json"]
        return known[e] ?? UTType(filenameExtension: e)?.preferredMIMEType ?? "application/octet-stream"
    }
}

/// Just enough ZIP to unpack web apps, refusing any path that leaves the box.
enum Zip {
    static func unpack(_ zip: URL, to root: URL) throws -> String {
        let d = try Data(contentsOf: zip, options: .mappedIfSafe); func u16(_ i: Int) -> Int { Int(d[i]) | Int(d[i + 1]) << 8 }; func u32(_ i: Int) -> Int { u16(i) | u16(i + 2) << 16 }
        let bad = Oops("That ZIP is damaged"); guard d.count >= 22 else { throw bad }
        var e = d.count - 22; while e >= 0, u32(e) != 0x06054b50 { e -= 1; if e < d.count - 65600 { throw bad } }; guard e >= 0 else { throw bad }
        let base = root.standardizedFileURL; try FileManager.default.createDirectory(at: base, withIntermediateDirectories: true); var p = u32(e + 16), best: String?, total = 0
        for _ in 0..<u16(e + 10) {
            guard p + 46 <= d.count, u32(p) == 0x02014b50 else { throw bad }
            let method = u16(p + 10), packed = u32(p + 20), size = u32(p + 24), n = u16(p + 28), local = u32(p + 42); guard p + 46 + n <= d.count, local + 30 <= d.count else { throw bad }
            let name = String(decoding: d[(p + 46)..<(p + 46 + n)], as: UTF8.self).replacingOccurrences(of: "\\", with: "/"); p += 46 + n + u16(p + 30) + u16(p + 32)
            if name.hasSuffix("/") || name.hasPrefix("__MACOSX/") { continue }
            let f = base.appendingPathComponent(name).standardizedFileURL; guard f.path.hasPrefix(base.path + "/") else { throw Oops("That ZIP tries to write outside its box, so it was not opened") }
            total += size; guard total < 2 << 30 else { throw Oops("That ZIP is too big to unpack") }
            let s = local + 30 + u16(local + 26) + u16(local + 28); guard s + packed <= d.count else { throw bad }; let raw = d.subdata(in: s..<(s + packed)), out: Data
            switch method { case 0: out = raw; case 8: out = size == 0 ? Data() : try (raw as NSData).decompressed(using: .zlib) as Data; default: throw Oops("That ZIP uses a format Dabba can't read") }
            try FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true); try out.write(to: f)
            if f.lastPathComponent.lowercased() == "index.html" { let rel = String(f.path.dropFirst(base.path.count + 1)); if best == nil || rel.split(separator: "/").count < best!.split(separator: "/").count { best = rel } }
        }
        guard let b = best else { throw Oops("There is no index.html in that ZIP, so there is nothing to open. Try it in a Linux box.") }; return b
    }
}
