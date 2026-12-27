package in.dabba.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.Process;
import android.provider.OpenableColumns;
import android.view.View;
import android.webkit.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.*;

/** The stack of boxes. */
public class MainActivity extends Activity {
  private static final String HELPER = "in.dabba.apps"; private static final int SLOTS = 4;
  private static final Map<String, String> CODE = new HashMap<String, String>(); static { String[] m = {"py","python","js","javascript","sh","shell","c","c","cpp","cpp","cc","cpp","mjs","node","lua","lua","rb","ruby","php","php","pl","perl"}; for (int i = 0; i < m.length; i += 2) CODE.put(m[i], m[i + 1]); }
  private static boolean started; private Web web; private volatile SynchronousQueue<Object> picked;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(null); if (!started) { Web.separate("home"); started = true; } bars();
    web = new Web(this) { Object call(String m, JSONObject p) throws Exception { return rpc(m, p); } }; setContentView(web.view); web.view.setBackgroundColor(0);
    web.view.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return Web.CORE.equals(r.getUrl().getHost()) ? Web.asset(getAssets(), r.getUrl().getPath(), true) : Web.deny(); }
      public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
      @Override public void onPageFinished(WebView v, String u) { web.connect(); }
    });
    web.view.loadUrl(Web.ORIGIN + "/home.html"); shared(getIntent());
  }
  private void bars() { boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; int c = dark ? 0xff131c22 : 0xffeef3f4; getWindow().setStatusBarColor(c); getWindow().setNavigationBarColor(c); getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10 /* light navigation bar */); }
  @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); bars(); }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); shared(i); }
  @Override public void onBackPressed() { web.back(new Runnable() { public void run() { moveTaskToBack(true); } }); }

  /** A file opened with or shared to Dabba from another app. */
  private void shared(Intent i) {
    if (i == null || !(Intent.ACTION_SEND.equals(i.getAction()) || Intent.ACTION_VIEW.equals(i.getAction()))) return;
    final Uri u = Intent.ACTION_VIEW.equals(i.getAction()) ? i.getData() : (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM); setIntent(new Intent()); if (u == null || !"content".equals(u.getScheme())) return;
    new AlertDialog.Builder(this).setMessage("Put " + name(u) + " in a box?").setNegativeButton("Not now", null).setPositiveButton("Add box", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      web.pool.execute(new Runnable() { public void run() { String m = null; try { bring(u); } catch (Exception e) { m = e.getMessage(); } final String t = m; web.ui.post(new Runnable() { public void run() { if (t != null) new AlertDialog.Builder(MainActivity.this).setMessage(t).setPositiveButton("OK", null).show(); web.view.reload(); } }); } }); } }).show();
  }

  private Object rpc(String m, JSONObject p) throws Exception {
    if (m.equals("host")) return new JSONObject().put("os", "android").put("apps", helper() != null);
    if (m.equals("list")) return Store.list(this);
    if (m.equals("create")) return create(p);
    if (m.equals("import")) { Uri u = pick(); return u == null ? null : bring(u); }
    if (m.equals("apps")) { final Intent i = helper(); if (i == null) throw new Exception("Dabba Apps is not installed"); web.onUi(new Callable<Void>() { public Void call() { startActivity(i); return null; } }); return null; }
    String id = p.getString("id"); Store.dir(this, id);
    if (m.equals("update")) { Store.patch(this, id, p, false); return null; }
    if (m.equals("size")) { long n = 0; for (File f : Store.all(this, id)) n += Store.size(f); return n; }
    if (m.equals("remove")) { stop(slotOf(id)); Store.drop(this, id); for (File f : Store.all(this, id)) Store.delete(f); return null; }
    if (m.equals("open")) { open(id); return null; }
    throw new Exception("Not available here");
  }
  private JSONObject create(JSONObject p) throws Exception {
    String t = p.getString("type"); if (!Arrays.asList("linux", "code", "site").contains(t)) throw new Exception("Unknown kind of box");
    JSONObject b = new JSONObject().put("id", Store.newId()).put("type", t).put("name", p.getString("name")).put("net", p.optBoolean("net", true)); if (p.has("lang")) b.put("lang", p.getString("lang")); if (p.has("url")) b.put("url", p.getString("url"));
    File d = Store.dir(this, b.getString("id")); d.mkdirs(); if (p.has("source")) Store.write(new File(d, "source.txt"), p.getString("source")); return Store.add(this, b);
  }

  // Slots: each open box holds one process. Opening a fifth box closes the one used longest ago.
  private SharedPreferences slots() { return getSharedPreferences("slots", MODE_PRIVATE); }
  private int slotOf(String id) { for (int i = 0; i < SLOTS; i++) if (id.equals(slots().getString("s" + i, null))) return i; return -1; }
  private int pid(int slot) { List<ActivityManager.RunningAppProcessInfo> l = ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getRunningAppProcesses(); if (l != null) for (ActivityManager.RunningAppProcessInfo x : l) if (x.processName.equals(getPackageName() + ":s" + slot)) return x.pid; return 0; }
  private void stop(int slot) throws InterruptedException {
    if (slot < 0) return; for (ActivityManager.AppTask t : ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getAppTasks()) { try { ComponentName c = t.getTaskInfo().baseIntent.getComponent(); if (c != null && c.getClassName().endsWith("$S" + slot)) t.finishAndRemoveTask(); } catch (RuntimeException ignored) {} }
    int p = pid(slot); if (p != 0) Process.killProcess(p); for (int i = 0; i < 40 && pid(slot) != 0; i++) Thread.sleep(50); slots().edit().remove("s" + slot).commit();
  }
  private synchronized void open(String id) throws Exception {
    Store.get(this, id); int s = slotOf(id); long old = Long.MAX_VALUE;
    if (s < 0) { for (int i = 0; i < SLOTS; i++) { long t = pid(i) == 0 ? 0 : slots().getLong("t" + i, 1); if (t < old) { old = t; s = i; } } stop(s); }
    slots().edit().putString("s" + s, id).putLong("t" + s, System.currentTimeMillis()).commit(); Store.patch(this, id, null, true);
    final Intent i = new Intent().setClassName(getPackageName(), "in.dabba.app.BoxActivity$S" + s).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); web.onUi(new Callable<Void>() { public Void call() { startActivity(i); return null; } });
  }

  // Bringing files in
  private Uri pick() throws Exception {
    final SynchronousQueue<Object> q = picked = new SynchronousQueue<Object>(); web.onUi(new Callable<Void>() { public Void call() { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1); return null; } }); Object o = q.take(); return o instanceof Uri ? (Uri) o : null;
  }
  @Override protected void onActivityResult(int c, int r, final Intent d) { final SynchronousQueue<Object> q = picked; picked = null; if (c == 1 && q != null) web.pool.execute(new Runnable() { public void run() { try { q.offer(d != null && d.getData() != null ? d.getData() : new Object(), 5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {} } }); }
  private Intent helper() { return getPackageManager().getLaunchIntentForPackage(HELPER); }
  private String name(Uri u) { Cursor c = null; try { c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null); if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0); } catch (RuntimeException ignored) {} finally { if (c != null) c.close(); } String s = u.getLastPathSegment(); return s == null ? "file" : s.substring(s.lastIndexOf('/') + 1); }

  private JSONObject bring(final Uri u) throws Exception {
    String full = name(u); int dot = full.lastIndexOf('.'); String ext = dot < 0 ? "" : full.substring(dot + 1).toLowerCase(Locale.ROOT), title = dot > 0 ? full.substring(0, dot) : full; if (title.length() > 40) title = title.substring(0, 40);
    if (Arrays.asList("apk", "apks", "xapk", "apkm").contains(ext)) {
      final Intent i = helper(); if (i == null) return new JSONObject().put("apk", true); i.setClassName(HELPER, HELPER + ".HomeActivity").setAction(Intent.ACTION_VIEW); i.setDataAndType(u, "application/vnd.android.package-archive"); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
      web.onUi(new Callable<Void>() { public Void call() { startActivity(i); return null; } }); return null;
    }
    if (Arrays.asList("exe", "msi", "bat").contains(ext)) throw new Exception("Windows programs need Windows. Add a Windows ISO or IMG disk as a box, then run the program in there.");
    String id = Store.newId(); File d = Store.dir(this, id); d.mkdirs(); JSONObject b = new JSONObject().put("id", id).put("name", title).put("net", true); boolean ok = false; InputStream in = getContentResolver().openInputStream(u); if (in == null) throw new Exception("That file could not be opened");
    try {
      if (ext.equals("zip")) { b.put("type", "web").put("entry", unzip(in, new File(d, "files"))); }
      else if (ext.equals("html") || ext.equals("htm")) { b.put("type", "web").put("entry", "index.html"); put(in, new File(d, "files/index.html")); }
      else if (Arrays.asList("iso", "img", "ima", "vfd").contains(ext)) { File f = new File(d, "disk." + ext); put(in, f); b.put("type", "disk").put("file", f.getName()).put("size", f.length()).put("net", false); }
      else if (CODE.containsKey(ext)) { b.put("type", "code").put("lang", CODE.get(ext)); put(in, new File(d, "source.txt")); }
      else throw new Exception("Dabba can't run ." + (ext.isEmpty() ? "?" : ext) + " files on their own. Bring it into a Linux box from that box's menu instead.");
      ok = true; return Store.add(this, b);
    } finally { in.close(); if (!ok) Store.delete(d); }
  }
  private static void put(InputStream in, File f) throws IOException { f.getParentFile().mkdirs(); OutputStream o = new FileOutputStream(f); try { Store.copy(in, o, Long.MAX_VALUE); } finally { o.close(); } }
  /** Unpacks safely inside root and returns the shallowest index.html. */
  static String unzip(InputStream in, File root) throws Exception {
    root.mkdirs(); String base = root.getCanonicalPath() + File.separator, best = null; long left = 4L << 30; int n = 0; ZipInputStream z = new ZipInputStream(new BufferedInputStream(in)); ZipEntry e;
    while ((e = z.getNextEntry()) != null) {
      if (++n > 50000) throw new Exception("That ZIP has too many files"); String name = e.getName().replace('\\', '/'); File f = new File(root, name).getCanonicalFile(); if (!f.getPath().startsWith(base)) { if (e.isDirectory()) continue; throw new Exception("That ZIP tries to write outside its box, so it was not opened"); }
      if (name.endsWith("/")) { f.mkdirs(); continue; } if (name.startsWith("__MACOSX/")) continue; f.getParentFile().mkdirs(); OutputStream o = new FileOutputStream(f); try { left -= Store.copy(z, o, left); } finally { o.close(); }
      if (f.getName().equalsIgnoreCase("index.html")) { String rel = f.getPath().substring(base.length()); if (best == null || depth(rel) < depth(best)) best = rel; }
    }
    if (best == null) throw new Exception("There is no index.html in that ZIP, so there is nothing to open. Try it in a Linux box."); return best;
  }
  private static int depth(String s) { int n = 0; for (char c : s.toCharArray()) if (c == '/') n++; return n; }
}
