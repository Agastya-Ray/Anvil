package in.dabba.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.AssetManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** WebView setup, local file serving, and the message port that pages use to call native code. */
abstract class Web {
  static final String CORE = "core.dabba.internal", APP = "app.dabba.internal", ORIGIN = "https://" + CORE;
  static final String OFFLINE = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:";
  final ExecutorService pool = Executors.newCachedThreadPool();
  final Handler ui = new Handler(Looper.getMainLooper());
  final Activity act; final WebView view; private WebMessagePort port;

  /** Runs off the main thread. Throw to send an error the page can show. */
  abstract Object call(String method, JSONObject p) throws Exception;

  static void separate(String suffix) { try { WebView.class.getMethod("setDataDirectorySuffix", String.class).invoke(null, suffix); } catch (Exception e) { throw new RuntimeException(e); } }

  @SuppressLint("SetJavaScriptEnabled") Web(Activity a) {
    act = a; view = new WebView(a); WebSettings s = view.getSettings();
    s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
    s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
    s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
  }
  /** Only for our own pages: a port handed to the top frame, which page frames cannot reach. */
  void connect() {
    if (port != null) { try { port.close(); } catch (Exception ignored) {} }
    WebMessagePort[] c = view.createWebMessageChannel(); port = c[0]; final WebMessagePort mine = port;
    mine.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
      @Override public void onMessage(WebMessagePort p, WebMessage m) { final String d = m.getData(); pool.execute(new Runnable() { public void run() { handle(mine, d); } }); }
    });
    view.postWebMessage(new WebMessage("dabba-port", new WebMessagePort[]{c[1]}), Uri.parse(ORIGIN));
  }
  private void handle(final WebMessagePort to, String data) {
    final JSONObject r = new JSONObject();
    try { JSONObject q = new JSONObject(data); r.put("id", q.get("id")); Object v;
      try { v = call(q.getString("method"), q.getJSONObject("params")); r.put("result", v == null ? JSONObject.NULL : v); }
      catch (Exception e) { r.put("error", e.getMessage() == null ? "Something went wrong" : e.getMessage()); }
    } catch (JSONException e) { return; }
    ui.post(new Runnable() { public void run() { try { to.postMessage(new WebMessage(r.toString())); } catch (IllegalStateException gone) { /* page closed */ } } });
  }
  <T> T onUi(final Callable<T> c) throws Exception { FutureTask<T> f = new FutureTask<T>(c); ui.post(f); try { return f.get(); } catch (ExecutionException e) { if (e.getCause() instanceof Exception) throw (Exception) e.getCause(); throw e; } }
  /** Forward the back button; the page answers false when it has nothing to close. */
  void back(final Runnable otherwise) {
    view.evaluateJavascript("(()=>{if(!window.dabbaBack)return false;const r=dabbaBack();return r===false?false:true})()", new ValueCallback<String>() { public void onReceiveValue(String v) { if (!"true".equals(v)) otherwise.run(); } });
  }

  static WebResourceResponse deny() { return reply(403, "Blocked", "text/plain", new ByteArrayInputStream(new byte[0]), 0, false); }
  static WebResourceResponse missing() { return reply(404, "Not Found", "text/plain", new ByteArrayInputStream(new byte[0]), 0, false); }
  static WebResourceResponse reply(int code, String why, String mime, InputStream in, long len, boolean offline) {
    Map<String, String> h = new HashMap<String, String>(); if (len >= 0) h.put("Content-Length", String.valueOf(len)); h.put("Cache-Control", "no-store"); h.put("X-Content-Type-Options", "nosniff"); if (offline) h.put("Content-Security-Policy", OFFLINE);
    boolean text = mime.startsWith("text/") || mime.endsWith("json") || mime.endsWith("svg+xml");
    return new WebResourceResponse(mime, text ? "utf-8" : null, code, why, h, in);
  }
  static WebResourceResponse asset(AssetManager am, String path, boolean offline) {
    try { InputStream in = am.open("core" + path); return reply(200, "OK", mime(path), in, in.available(), offline); } catch (IOException e) { return missing(); }
  }
  static WebResourceResponse file(File root, String path, boolean offline) {
    try { File f = new File(root, path).getCanonicalFile(); String base = root.getCanonicalPath();
      if (!f.getPath().equals(base) && !f.getPath().startsWith(base + File.separator)) return missing();
      if (f.isDirectory()) f = new File(f, "index.html"); if (!f.isFile()) return missing();
      return reply(200, "OK", mime(f.getName()), new BufferedInputStream(new FileInputStream(f)), f.length(), offline);
    } catch (IOException e) { return missing(); }
  }
  static InputStream slice(File f, long from, long to) throws IOException {
    int n = (int) Math.max(0, Math.min(to, f.length()) - from); if (n > 16 << 20) throw new IOException("range"); byte[] b = new byte[n];
    RandomAccessFile r = new RandomAccessFile(f, "r"); try { r.seek(from); r.readFully(b); } finally { r.close(); } return new ByteArrayInputStream(b);
  }
  static String mime(String n) {
    String e = n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    String[] t = {"html","text/html","htm","text/html","js","text/javascript","mjs","text/javascript","css","text/css","json","application/json","map","application/json","wasm","application/wasm","svg","image/svg+xml","woff2","font/woff2","woff","font/woff","ttf","font/ttf","otf","font/otf","webmanifest","application/manifest+json","webp","image/webp","avif","image/avif","ogg","audio/ogg","mp3","audio/mpeg","m4a","audio/mp4","wav","audio/wav","mp4","video/mp4","webm","video/webm","txt","text/plain","xml","text/xml"};
    for (int i = 0; i < t.length; i += 2) if (t[i].equals(e)) return t[i + 1];
    String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e); return m == null ? "application/octet-stream" : m;
  }
}
