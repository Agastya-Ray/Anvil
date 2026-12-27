import Foundation
import Network
import CryptoKit

/// Gives a box's virtual computer real internet. The emulator speaks the Wisp protocol over a WebSocket to this
/// loopback-only server, which opens the TCP connections. The secret path keeps other apps out.
final class Relay {
    private static let credit: UInt32 = 128
    private let q = DispatchQueue(label: "relay"), listener: NWListener, lan: Bool, token = (0..<24).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined(); private var clients: [ObjectIdentifier: Client] = [:]
    var url: String { "wisp://127.0.0.1:\(listener.port?.rawValue ?? 0)/\(token)/" }

    static func start(lan: Bool) async throws -> Relay {
        let r = try Relay(lan: lan)
        try await withCheckedThrowingContinuation { (k: CheckedContinuation<Void, Error>) in
            var done = false; r.listener.stateUpdateHandler = { s in guard !done else { return }; switch s { case .ready: done = true; k.resume(); case .failed(let e): done = true; k.resume(throwing: e); default: break } }
            r.listener.newConnectionHandler = { [weak r] c in guard let r else { return c.cancel() }; let x = Client(c, r); r.clients[ObjectIdentifier(x)] = x; x.start() }; r.listener.start(queue: r.q)
        }
        return r
    }
    private init(lan: Bool) throws { self.lan = lan; let p = NWParameters.tcp; p.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any); listener = try NWListener(using: p) }
    func stop() { q.async { [self] in listener.cancel(); clients.values.forEach { $0.end() }; clients = [:] } }

    /// The phone itself is never reachable from a box; the home network only when the person allows it.
    static func allowed(_ host: String, lan: Bool) -> Bool {
        guard let a = IPv4Address(host) else { return false }; let b = [UInt8](a.rawValue)
        if b[0] == 127 || b[0] == 0 || b[0] >= 224 { return false }; if lan { return true }
        return !(b[0] == 10 || (b[0] == 172 && b[1] & 0xf0 == 16) || (b[0] == 192 && b[1] == 168) || (b[0] == 169 && b[1] == 254) || (b[0] == 100 && b[1] & 0xc0 == 64))
    }

    private final class Client {
        let c: NWConnection; unowned let r: Relay; var buf = Data(), msg = Data(), open = false, streams: [UInt32: Stream] = [:]
        final class Stream { let c: NWConnection; var ready = false, queue: [Data] = [], sent = 0; init(_ c: NWConnection) { self.c = c } }
        init(_ c: NWConnection, _ r: Relay) { self.c = c; self.r = r }
        func start() { c.start(queue: r.q); read() }
        func end() { streams.values.forEach { $0.c.cancel() }; streams = [:]; c.cancel(); r.clients[ObjectIdentifier(self)] = nil }
        func read() { c.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] d, _, fin, err in guard let self else { return }; if let d { buf.append(d); guard parse() else { return end() } }; if fin || err != nil { return end() }; read() } }

        func parse() -> Bool {
            if !open {
                guard let e = buf.range(of: Data("\r\n\r\n".utf8)) else { return buf.count < 16384 }
                let l = String(decoding: buf[buf.startIndex..<e.lowerBound], as: UTF8.self).components(separatedBy: "\r\n"); buf = Data(buf[e.upperBound...])
                guard l[0] == "GET /\(r.token)/ HTTP/1.1", let k = l.first(where: { $0.lowercased().hasPrefix("sec-websocket-key:") })?.dropFirst(18).trimmingCharacters(in: .whitespaces) else { return false }
                let a = Data(Insecure.SHA1.hash(data: Data((k + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").utf8))).base64EncodedString()
                c.send(content: Data("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: \(a)\r\n\r\n".utf8), completion: .idempotent); open = true; send(3, 0, Relay.le(Relay.credit))
            }
            while buf.count >= 2 {
                let b = [UInt8](buf.prefix(14)); var n = Int(b[1] & 127), h = 2; guard b[1] & 128 != 0 else { return false }
                if n == 126 { guard b.count >= 4 else { return true }; n = Int(b[2]) << 8 | Int(b[3]); h = 4 } else if n == 127 { guard b.count >= 10 else { return true }; n = b[2..<10].reduce(0) { $0 << 8 | Int($1) }; h = 10 }
                guard n >= 0, n + msg.count <= 8 << 20 else { return false }; guard buf.count >= h + 4 + n else { return true }
                let k = Array(b[h..<(h + 4)]); var d = [UInt8](buf.dropFirst(h + 4).prefix(n)); for i in d.indices { d[i] ^= k[i & 3] }; buf = Data(buf.dropFirst(h + 4 + n))
                switch b[0] & 15 { case 8: return false; case 9: frame(10, Data(d)); case 10: break; default: msg.append(contentsOf: d); if b[0] & 128 != 0 { packet([UInt8](msg)); msg = Data() } }
            }
            return true
        }
        func packet(_ p: [UInt8]) {
            guard p.count >= 5 else { return }; let id = UInt32(p[1]) | UInt32(p[2]) << 8 | UInt32(p[3]) << 16 | UInt32(p[4]) << 24
            switch p[0] {
            case 1 where p.count > 8 && streams[id] == nil:
                let host = String(decoding: p[8...], as: UTF8.self), port = UInt16(p[6]) | UInt16(p[7]) << 8
                guard p[5] == 1 else { return send(4, id, Data([0x41])) }; guard streams.count < 256 else { return send(4, id, Data([0x49])) }; guard Relay.allowed(host, lan: r.lan), let np = NWEndpoint.Port(rawValue: port) else { return send(4, id, Data([0x48])) }
                let s = Stream(NWConnection(host: NWEndpoint.Host(host), port: np, using: .tcp)); streams[id] = s
                s.c.stateUpdateHandler = { [weak self, weak s] st in guard let self, let s else { return }; switch st { case .ready: s.ready = true; s.queue.forEach { self.push(id, s, $0) }; s.queue = []; self.pull(id, s); case .failed, .waiting: self.close(id, 0x42); default: break } }
                s.c.start(queue: r.q)
            case 2: if let s = streams[id] { let d = Data(p[5...]); if s.ready { push(id, s, d) } else { s.queue.append(d) } }
            case 4: streams.removeValue(forKey: id)?.c.cancel()
            default: break
            }
        }
        func push(_ id: UInt32, _ s: Stream, _ d: Data) { s.c.send(content: d, completion: .contentProcessed { [weak self] e in guard let self, streams[id] === s else { return }; if e != nil { return close(id, 3) }; s.sent += 1; if s.sent % Int(Relay.credit / 2) == 0 { send(3, id, Relay.le(Relay.credit)) } }) }
        func pull(_ id: UInt32, _ s: Stream) { s.c.receive(minimumIncompleteLength: 1, maximumLength: 16384) { [weak self] d, _, fin, err in guard let self, streams[id] === s else { return }; if let d, !d.isEmpty { send(2, id, d) }; if fin || err != nil { close(id, err == nil ? 2 : 3) } else { pull(id, s) } } }
        func close(_ id: UInt32, _ why: UInt8) { if let s = streams.removeValue(forKey: id) { s.c.cancel(); send(4, id, Data([why])) } }
        func send(_ t: UInt8, _ id: UInt32, _ d: Data) { frame(2, Data([t]) + Relay.le(id) + d) }
        func frame(_ op: UInt8, _ d: Data) { let n = d.count; var h = Data([128 | op]); if n < 126 { h.append(UInt8(n)) } else if n < 65536 { h.append(contentsOf: [126, UInt8(n >> 8), UInt8(n & 255)]) } else { h.append(127); for i in (0..<8).reversed() { h.append(UInt8(n >> (8 * i) & 255)) } }; c.send(content: h + d, completion: .idempotent) }
    }
    static func le(_ v: UInt32) -> Data { Data([UInt8(v & 255), UInt8(v >> 8 & 255), UInt8(v >> 16 & 255), UInt8(v >> 24)]) }
}
