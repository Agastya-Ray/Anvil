package in.dabba.app;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Gives a box's virtual computer real internet. The emulator speaks the Wisp protocol over a WebSocket to this
 * loopback-only server, which opens the TCP connections. The secret path keeps other apps out.
 */
final class Relay implements Closeable {
  private static final int CREDIT = 128;
  private final ServerSocket server; private final boolean lan; private final String token; private volatile boolean open = true;
  private final Set<Socket> all = Collections.newSetFromMap(new ConcurrentHashMap<Socket, Boolean>());

  Relay(boolean lan) throws IOException {
    this.lan = lan; server = new ServerSocket(0, 4, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
    byte[] b = new byte[24]; new SecureRandom().nextBytes(b); StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x & 255)); token = s.toString();
    go(new Task() { void run2() throws IOException { while (open) { final Socket c = server.accept(); go(new Task() { void run2() throws IOException { new Client(c).serve(); } }); } } });
  }
  String url() { return "wisp://127.0.0.1:" + server.getLocalPort() + "/" + token + "/"; }
  @Override public void close() { open = false; try { server.close(); } catch (IOException ignored) {} for (Socket s : all) shut(s); }

  private abstract static class Task implements Runnable { abstract void run2() throws IOException; public void run() { try { run2(); } catch (IOException ignored) {} catch (RuntimeException ignored) {} } }
  private static void go(Task t) { Thread th = new Thread(t, "relay"); th.setDaemon(true); th.start(); }
  private static void shut(Socket s) { try { s.close(); } catch (IOException ignored) {} }

  /** The phone itself is never reachable from a box; the home network only when the person allows it. */
  static boolean allowed(InetAddress a, boolean lan) {
    if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isMulticastAddress()) return false;
    try { if (NetworkInterface.getByInetAddress(a) != null) return false; } catch (SocketException e) { return false; }
    if (lan) return true; byte[] b = a.getAddress();
    if (a.isLinkLocalAddress() || a.isSiteLocalAddress()) return false;
    if (b.length == 4) return !((b[0] & 255) == 100 && (b[1] & 192) == 64) && b[0] != 0 && (b[0] & 255) < 240;
    return (b[0] & 0xfe) != 0xfc;
  }

  private final class Client {
    final Socket s; final DataInputStream in; final OutputStream out; final Map<Integer, Stream> streams = new ConcurrentHashMap<Integer, Stream>();
    Client(Socket s) throws IOException { this.s = s; all.add(s); s.setTcpNoDelay(true); in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 65536)); out = s.getOutputStream(); }

    void serve() throws IOException {
      try {
        s.setSoTimeout(10000); if (!handshake()) return; s.setSoTimeout(0); send(3, 0, le(CREDIT));
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (open) {
          int a = in.readUnsignedByte(), b = in.readUnsignedByte(), op = a & 15; long n = b & 127; if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong();
          if ((b & 128) == 0 || n < 0 || n + msg.size() > 8 << 20) return; byte[] k = new byte[4], d = new byte[(int) n]; in.readFully(k); in.readFully(d); for (int i = 0; i < d.length; i++) d[i] ^= k[i & 3];
          if (op == 8) return; if (op == 9) { frame(10, d, d.length); continue; } if (op == 10) continue;
          msg.write(d); if ((a & 128) != 0) { packet(msg.toByteArray()); msg.reset(); }
        }
      } finally { for (Stream t : streams.values()) t.end(); all.remove(s); shut(s); }
    }
    boolean handshake() throws IOException {
      StringBuilder h = new StringBuilder(); while (h.indexOf("\r\n\r\n") < 0) { if (h.length() > 16384) return false; h.append((char) in.readUnsignedByte()); }
      String key = null; String[] l = h.toString().split("\r\n"); if (!MessageDigest.isEqual(l[0].getBytes("UTF-8"), ("GET /" + token + "/ HTTP/1.1").getBytes("UTF-8"))) { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes("UTF-8")); return false; }
      for (String x : l) if (x.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")) key = x.substring(18).trim(); if (key == null) return false;
      try { byte[] d = MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("UTF-8")); out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + b64(d) + "\r\n\r\n").getBytes("UTF-8")); } catch (NoSuchAlgorithmException e) { return false; }
      return true;
    }
    void packet(byte[] p) throws IOException {
      if (p.length < 5) return; final int id = (p[1] & 255) | (p[2] & 255) << 8 | (p[3] & 255) << 16 | (p[4] & 255) << 24; Stream t = streams.get(id);
      if (p[0] == 1 && p.length > 8 && t == null) {
        if (p[5] != 1) { send(4, id, new byte[]{0x41}); return; }
        if (streams.size() >= 256) { send(4, id, new byte[]{0x49}); return; }
        final Stream n = new Stream(id, new String(p, 8, p.length - 8, "UTF-8"), (p[6] & 255) | (p[7] & 255) << 8); streams.put(id, n);
        go(new Task() { void run2() { n.pump(); } });
      } else if (p[0] == 2 && t != null) t.q.offer(Arrays.copyOfRange(p, 5, p.length)); else if (p[0] == 4 && t != null) { streams.remove(id); t.q.offer(END); }
    }
    void send(int type, int id, byte[] d) throws IOException { byte[] b = new byte[5 + d.length]; b[0] = (byte) type; for (int i = 0; i < 4; i++) b[1 + i] = (byte) (id >>> 8 * i); System.arraycopy(d, 0, b, 5, d.length); frame(2, b, b.length); }
    synchronized void frame(int op, byte[] d, int n) throws IOException {
      byte[] h = n < 126 ? new byte[]{0, (byte) n} : n < 65536 ? new byte[]{0, 126, (byte) (n >> 8), (byte) n} : new byte[]{0, 127, 0, 0, 0, 0, (byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n}; h[0] = (byte) (128 | op);
      byte[] f = new byte[h.length + n]; System.arraycopy(h, 0, f, 0, h.length); System.arraycopy(d, 0, f, h.length, n); out.write(f); out.flush();
    }
    final class Stream {
      final int id, port; final String host; final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<byte[]>(); final Socket c = new Socket();
      Stream(int id, String host, int port) { this.id = id; this.host = host; this.port = port; }
      void end() { streams.remove(id); q.offer(END); all.remove(c); shut(c); }
      void pump() {
        int why = 0x03;
        try {
          InetAddress a = InetAddress.getByName(host); if (!allowed(a, lan)) { why = 0x48; throw new IOException("blocked"); }
          why = 0x42; all.add(c); c.connect(new InetSocketAddress(a, port), 15000); c.setTcpNoDelay(true); why = 0x03; final OutputStream o = c.getOutputStream();
          go(new Task() { void run2() throws IOException { try { int n = 0; for (;;) { byte[] d = q.take(); if (d == END) { shut(c); return; } o.write(d); if (streams.containsKey(id) && ++n >= CREDIT / 2) { n = 0; send(3, id, le(CREDIT - Math.min(q.size(), CREDIT - 1))); } } } catch (InterruptedException e) { shut(c); } catch (IOException e) { shut(c); } } });
          InputStream i = c.getInputStream(); byte[] b = new byte[16384]; int n; while ((n = i.read(b)) >= 0) if (n > 0) send(2, id, Arrays.copyOf(b, n)); why = 0x02;
        } catch (IOException e) { /* reported below */ }
        boolean live = streams.containsKey(id); end(); if (live) try { send(4, id, new byte[]{(byte) why}); } catch (IOException ignored) {}
      }
    }
  }
  private static final byte[] END = new byte[0];
  private static byte[] le(int v) { return new byte[]{(byte) v, (byte) (v >> 8), (byte) (v >> 16), (byte) (v >> 24)}; }
  private static String b64(byte[] d) { return Base64.getEncoder().encodeToString(d); }
}
