package in.dabba.app;

import android.content.Context;
import java.io.*;
import java.security.SecureRandom;
import org.json.*;

/** The list of boxes, and each box's folder. Only the home process writes the list. */
final class Store {
  private Store() {}
  static File dir(Context c, String id) { if (!id.matches("b[0-9a-f]{12}")) throw new IllegalArgumentException("Unknown box"); return new File(new File(c.getFilesDir(), "boxes"), id); }
  private static File index(Context c) { return new File(c.getFilesDir(), "boxes.json"); }
  static synchronized JSONArray list(Context c) throws Exception { File f = index(c); return f.exists() ? new JSONArray(text(f)) : new JSONArray(); }
  static JSONObject get(Context c, String id) throws Exception { JSONArray a = list(c); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getString("id").equals(id)) return a.getJSONObject(i); throw new Exception("This box was deleted"); }
  static synchronized void save(Context c, JSONArray a) throws IOException { write(index(c), a.toString()); }
  static String newId() { byte[] b = new byte[6]; new SecureRandom().nextBytes(b); StringBuilder s = new StringBuilder("b"); for (byte x : b) s.append(String.format("%02x", x & 255)); return s.toString(); }
  static synchronized JSONObject add(Context c, JSONObject b) throws Exception {
    JSONArray a = list(c), n = new JSONArray(); n.put(b); for (int i = 0; i < a.length(); i++) n.put(a.get(i)); save(c, n); return b;
  }
  /** Merge a patch into one box, optionally moving it to the top of the stack. */
  static synchronized void patch(Context c, String id, JSONObject p, boolean top) throws Exception {
    JSONArray a = list(c), n = new JSONArray(); JSONObject hit = null;
    for (int i = 0; i < a.length(); i++) { JSONObject b = a.getJSONObject(i); if (b.getString("id").equals(id)) { hit = b; if (p != null) { java.util.Iterator<String> k = p.keys(); while (k.hasNext()) { String s = k.next(); if (!s.equals("id") && !s.equals("type") && !s.equals("file")) b.put(s, p.get(s)); } } if (top) continue; } n.put(b); }
    if (hit == null) throw new Exception("This box was deleted");
    if (top) { JSONArray t = new JSONArray(); t.put(hit); for (int i = 0; i < n.length(); i++) t.put(n.get(i)); n = t; }
    save(c, n);
  }
  static synchronized void drop(Context c, String id) throws Exception { JSONArray a = list(c), n = new JSONArray(); for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).getString("id").equals(id)) n.put(a.get(i)); save(c, n); }

  static String text(File f) throws IOException { InputStream in = new FileInputStream(f); try { ByteArrayOutputStream o = new ByteArrayOutputStream(); copy(in, o, Long.MAX_VALUE); return o.toString("UTF-8"); } finally { in.close(); } }
  static void write(File f, String s) throws IOException {
    File t = new File(f.getPath() + ".tmp"); f.getParentFile().mkdirs(); FileOutputStream o = new FileOutputStream(t);
    try { o.write(s.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); } if (!t.renameTo(f)) throw new IOException("Phone storage may be full");
  }
  static long copy(InputStream in, OutputStream out, long max) throws IOException { byte[] b = new byte[65536]; long n = 0; int r; while ((r = in.read(b)) > 0) { n += r; if (n > max) throw new IOException("That file is too big to unpack"); out.write(b, 0, r); } return n; }
  static long size(File f) { if (!f.exists()) return 0; if (f.isFile()) return f.length(); long n = 0; File[] k = f.listFiles(); if (k != null) for (File x : k) n += size(x); return n; }
  static void delete(File f) { File[] k = f.listFiles(); if (k != null) for (File x : k) delete(x); f.delete(); }
  /** Every folder the box owns: its files, and its private browser storage. */
  static java.util.List<File> all(Context c, String id) {
    java.util.List<File> l = new java.util.ArrayList<File>(); l.add(dir(c, id));
    for (File root : new File[]{new File(c.getApplicationInfo().dataDir), c.getCacheDir()}) { File[] k = root.listFiles(); if (k != null) for (File x : k) if (x.getName().endsWith("_" + id)) l.add(x); }
    return l;
  }
}
