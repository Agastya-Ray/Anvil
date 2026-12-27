package in.dabba.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.os.Process;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Callable;
import org.json.*;

/** One open box. Each slot is its own process with its own browser storage, so boxes cannot see each other. */
public class BoxActivity extends Activity {
  public static class S0 extends BoxActivity {} public static class S1 extends BoxActivity {} public static class S2 extends BoxActivity {} public static class S3 extends BoxActivity {}
  private static String mine; // the box this process belongs to, for its whole life
  private JSONObject box; private String id, type; private boolean net, own; private Web web; private Relay relay; private FrameLayout root;
  private View full; private WebChromeClient.CustomViewCallback fullDone; private ValueCallback<Uri[]> chooser; private PermissionRequest ask; private String[] askFor; private GeolocationPermissions.Callback geo; private String geoOrigin; private byte[] saving;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(null); id = getIntent().getStringExtra("id");
    if (id == null || (mine != null && !mine.equals(id))) { leave(); return; }
    try { box = Store.get(this, id); type = box.getString("type"); } catch (Exception e) { Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show(); leave(); return; }
    if (mine == null) { mine = id; Web.separate(id); }
    net = type.equals("site") || box.optBoolean("net"); own = !type.equals("web") && !type.equals("site");
    int color = type.equals("site") ? 0xff6d3a88 : type.equals("web") ? 0xff1f4e9e : type.equals("code") ? 0xfff4ae0b : type.equals("linux") ? 0xff1c7a4c : 0xffc1392b;
    getWindow().setStatusBarColor(color); getWindow().setNavigationBarColor(0xff1b272c); if (type.equals("code")) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    setTaskDescription(new ActivityManager.TaskDescription(box.optString("name"), null, color));
    root = new FrameLayout(this); setContentView(root); web = new Web(this) { Object call(String m, JSONObject p) throws Exception { return rpc(m, p); } };
    root.addView(web.view); web.view.setWebViewClient(new Client()); web.view.setWebChromeClient(new Chrome());
    if (!own) web.view.setDownloadListener(new DownloadListener() { public void onDownloadStart(String u, String ua, String cd, String mt, long n) { download(u, ua, cd, mt); } });
    web.view.loadUrl(own ? Web.ORIGIN + "/" + type + ".html" : type.equals("web") ? "https://" + Web.APP + "/" + box.optString("entry", "index.html") : box.optString("url"));
  }

  private Object rpc(String m, JSONObject p) throws Exception {
    File src = new File(Store.dir(this, id), "source.txt");
    if (m.equals("box")) return box;
    if (m.equals("read")) return src.exists() ? Store.text(src) : "";
    if (m.equals("write")) { Store.write(src, p.getString("text")); return null; }
    if (m.equals("relay")) { if (!net) throw new Exception("Internet is off for this box"); synchronized (this) { if (relay == null) relay = new Relay(box.optBoolean("lan")); } return new JSONObject().put("url", relay.url()); }
    if (m.equals("saveFile")) { saving = android.util.Base64.decode(p.getString("data"), 0); final Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, p.getString("name"));
      web.onUi(new Callable<Void>() { public Void call() { startActivityForResult(i, 2); return null; } }); return false; }
    if (m.equals("exit")) { web.onUi(new Callable<Void>() { public Void call() { leave(); return null; } }); return null; }
    throw new Exception("Not available here");
  }
  /** Close the box and free its memory straight away. */
  private void leave() {
    if (front) startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); /* not if the person already moved to another app */ finishAndRemoveTask(); if (relay != null) relay.close();
    new Handler().postDelayed(new Runnable() { public void run() { Process.killProcess(Process.myPid()); } }, 300);
  }
  private void download(String u, String ua, String cd, String mt) {
    if (!net || !(u.startsWith("http://") || u.startsWith("https://"))) { Toast.makeText(this, "This box can't save that kind of download", Toast.LENGTH_LONG).show(); return; }
    try { String n = URLUtil.guessFileName(u, cd, mt); DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u)).setMimeType(mt).addRequestHeader("User-Agent", ua).setTitle(n).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, n);
      String c = CookieManager.getInstance().getCookie(u); if (c != null) r.addRequestHeader("Cookie", c); ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r); Toast.makeText(this, "Downloading " + n, Toast.LENGTH_SHORT).show();
    } catch (RuntimeException e) { Toast.makeText(this, "The download could not start", Toast.LENGTH_LONG).show(); }
  }

  private final class Client extends WebViewClient {
    @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
      Uri u = r.getUrl(); String h = u.getHost(), path = u.getPath() == null ? "/" : u.getPath();
      if (own && Web.CORE.equals(h)) {
        if (path.startsWith("/__disk/")) return disk(path); return Web.asset(getAssets(), path, !net);
      }
      if (type.equals("web") && Web.APP.equals(h)) return Web.file(new File(Store.dir(BoxActivity.this, id), "files"), path, !net);
      if ("https".equals(u.getScheme()) || "http".equals(u.getScheme())) return net ? null : Web.deny();
      return null;
    }
    private WebResourceResponse disk(String path) {
      try { File f = new File(Store.dir(BoxActivity.this, id), box.getString("file")); java.util.regex.Matcher m = java.util.regex.Pattern.compile("/__disk/" + id + "/disk(?:-(\\d+)-(\\d+))?\\.\\w+").matcher(path); if (!m.matches()) return Web.missing();
        if (m.group(1) == null) return Web.reply(200, "OK", "application/octet-stream", new FileInputStream(f), f.length(), false);
        InputStream in = Web.slice(f, Long.parseLong(m.group(1)), Long.parseLong(m.group(2))); return Web.reply(200, "OK", "application/octet-stream", in, in.available(), false);
      } catch (Exception e) { return Web.missing(); }
    }
    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
      final Uri u = r.getUrl(); String s = u.getScheme();
      if (own) return r.isForMainFrame() && !Web.CORE.equals(u.getHost());
      if ("http".equals(s) || "https".equals(s) || "about".equals(s) || "blob".equals(s) || "data".equals(s)) return false;
      if (r.hasGesture() && !"intent".equals(s) && !"file".equals(s) && !"content".equals(s)) new AlertDialog.Builder(BoxActivity.this).setMessage("Leave the box and open this link in another app?").setNegativeButton("Stay", null).setPositiveButton("Open", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { try { startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (ActivityNotFoundException e) { Toast.makeText(BoxActivity.this, "No app on this phone opens that link", Toast.LENGTH_LONG).show(); } } }).show();
      return true;
    }
    @Override public void onPageFinished(WebView v, String url) { if (own && url.startsWith(Web.ORIGIN + "/")) web.connect(); }
  }
  private final class Chrome extends WebChromeClient {
    @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
      if (chooser != null) chooser.onReceiveValue(null); chooser = cb; Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
      try { startActivityForResult(i, 1); } catch (ActivityNotFoundException e) { chooser = null; return false; } return true;
    }
    @Override public void onPermissionRequest(PermissionRequest r) {
      List<String> web = new ArrayList<String>(), sys = new ArrayList<String>();
      for (String x : r.getResources()) {
        if (x.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE) && box.optBoolean("cam")) { web.add(x); sys.add(Manifest.permission.CAMERA); }
        if (x.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE) && box.optBoolean("mic")) { web.add(x); sys.add(Manifest.permission.RECORD_AUDIO); }
        if (x.equals(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) web.add(x);
      }
      if (web.isEmpty() || own) { r.deny(); return; } askFor = web.toArray(new String[0]); if (has(sys)) r.grant(askFor); else { ask = r; requestPermissions(sys.toArray(new String[0]), 3); }
    }
    @Override public void onPermissionRequestCanceled(PermissionRequest r) { ask = null; }
    @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback cb) {
      if (own || !box.optBoolean("loc")) { cb.invoke(o, false, false); return; }
      if (has(Arrays.asList(Manifest.permission.ACCESS_COARSE_LOCATION))) cb.invoke(o, true, false); else { geo = cb; geoOrigin = o; requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, 4); }
    }
    @Override public void onShowCustomView(View v, CustomViewCallback cb) { if (full != null) { cb.onCustomViewHidden(); return; } full = v; fullDone = cb; v.setBackgroundColor(Color.BLACK); root.addView(v, new FrameLayout.LayoutParams(-1, -1)); bars(false); }
    @Override public void onHideCustomView() { if (full == null) return; root.removeView(full); full = null; fullDone.onCustomViewHidden(); bars(true); }
  }
  private void bars(boolean show) { getWindow().getDecorView().setSystemUiVisibility(show ? 0 : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY); }
  private boolean has(List<String> l) { for (String p : l) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false; return true; }
  @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
    boolean ok = g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED, every = g.length > 0; for (int x : g) every &= x == PackageManager.PERMISSION_GRANTED;
    if (code == 3 && ask != null) { if (every) ask.grant(askFor); else ask.deny(); ask = null; } if (code == 4 && geo != null) { geo.invoke(geoOrigin, ok, false); geo = null; }
  }
  @Override protected void onActivityResult(int code, int res, Intent d) {
    if (code == 1 && chooser != null) { Uri[] u = null; if (res == RESULT_OK && d != null) { ClipData c = d.getClipData(); if (c != null) { u = new Uri[c.getItemCount()]; for (int i = 0; i < u.length; i++) u[i] = c.getItemAt(i).getUri(); } else if (d.getData() != null) u = new Uri[]{d.getData()}; } chooser.onReceiveValue(u); chooser = null; }
    if (code == 2 && res == RESULT_OK && d != null && d.getData() != null && saving != null) { final Uri u = d.getData(); final byte[] b = saving; saving = null;
      web.pool.execute(new Runnable() { public void run() { String m = "Saved"; try { OutputStream o = getContentResolver().openOutputStream(u); try { o.write(b); } finally { o.close(); } } catch (Exception e) { m = "That file could not be saved"; } final String t = m; web.ui.post(new Runnable() { public void run() { Toast.makeText(BoxActivity.this, t, Toast.LENGTH_SHORT).show(); } }); } }); }
  }
  @Override public void onBackPressed() {
    if (web == null) { finish(); return; } if (full != null) { root.removeView(full); full = null; fullDone.onCustomViewHidden(); bars(true); return; }
    if (own) web.back(new Runnable() { public void run() { leave(); } }); else if (web.view.canGoBack()) web.view.goBack(); else leave();
  }
  private boolean front = true;
  @Override protected void onResume() { super.onResume(); front = true; }
  @Override protected void onStop() { front = false; super.onStop(); CookieManager.getInstance().flush(); }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); }
}
