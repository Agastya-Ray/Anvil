package in.dabba.apps;

import android.app.*;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.os.Process;
import android.provider.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Shows the apps living in the space, and adds more. */
public class HomeActivity extends Activity {
  private LauncherApps la; private Uri incoming; private String note;

  @Override protected void onCreate(Bundle b) { super.onCreate(b); if (Admin.inSpace(this)) { Admin.setup(this); finish(); return; } la = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE); take(getIntent()); }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); take(i); }
  private void take(Intent i) { if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null && "content".equals(i.getData().getScheme())) { incoming = i.getData(); setIntent(new Intent()); } }
  @Override protected void onResume() { super.onResume(); if (la == null) return; draw(); if (incoming != null && space() != null) { Uri u = incoming; incoming = null; send(u); } }

  /** The user handle of our space, or null. */
  private UserHandle space() { UserHandle me = Process.myUserHandle(); for (UserHandle u : ((UserManager) getSystemService(USER_SERVICE)).getUserProfiles()) if (!u.equals(me)) try { if (la.isPackageEnabled(getPackageName(), u)) return u; } catch (RuntimeException ignored) {} return null; }
  private boolean allowed() { try { return (Boolean) DevicePolicyManager.class.getMethod("isProvisioningAllowed", String.class).invoke(Admin.dpm(this), DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE); } catch (Exception e) { return false; } }

  private void draw() {
    Ui.bars(this, 0xffc1392b); LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
    LinearLayout head = Ui.column(this); head.setBackgroundColor(0xffc1392b); TextView h = Ui.text(this, "Android apps", 30, 0xffffffff, true); h.setPadding(0, 0, 0, 0); head.addView(h); page.addView(head);
    ScrollView sv = new ScrollView(this); LinearLayout l = Ui.column(this); sv.addView(l); page.addView(sv, new LinearLayout.LayoutParams(-1, -1)); setContentView(page);
    final UserHandle u = space(); int ink = Ui.ink(this), onInk = Ui.dark(this) ? 0xff131c22 : 0xffeef3f4, field = Ui.dark(this) ? 0xff26353e : 0xffd9e3e6;
    if (note != null) l.addView(Ui.text(this, note, 16, 0xffc1392b, true));
    if (u == null) {
      boolean ok = allowed(); l.addView(Ui.text(this, ok ? "Make a separate space" : "This phone won't allow a separate space", 24, ink, true));
      l.addView(Ui.text(this, ok ? "Apps in the space get their own logins, files and storage. They can't see your normal apps or photos. Android calls this a work profile, and it stays yours: nobody else can control it." : "Either a work profile already exists, or the phone maker has switched this off for apps like this one. Your phone may have its own version: look for App clone or Private space in Settings.", 17, Ui.soft(this), false));
      if (ok) l.addView(Ui.button(this, "Make the space", ink, onInk, new View.OnClickListener() { public void onClick(View v) {
        Intent i = new Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, Admin.me(HomeActivity.this)).putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true).putExtra("android.app.extra.PROVISIONING_ALLOW_OFFLINE", true /* carry on if Google's setup component cannot update */);
        try { startActivityForResult(i, 1); } catch (RuntimeException e) { note = "The phone would not start making the space."; draw(); } } }));
      return;
    }
    List<LauncherActivityInfo> apps = new ArrayList<LauncherActivityInfo>(); for (LauncherActivityInfo a : la.getActivityList(null, u)) if (!a.getComponentName().getPackageName().equals(getPackageName())) apps.add(a); sort(apps);
    if (apps.isEmpty()) l.addView(Ui.text(this, "The space is empty, or paused in your phone's quick settings.", 17, Ui.soft(this), false));
    grid(l, apps, true, new Pick() { public void on(LauncherActivityInfo a, View v) { try { la.startMainActivity(a.getComponentName(), u, null, null); } catch (RuntimeException e) { Toast.makeText(HomeActivity.this, "The space is paused. Turn it on in quick settings.", Toast.LENGTH_LONG).show(); } } });
    l.addView(Ui.button(this, "Copy an app from this phone", ink, onInk, new View.OnClickListener() { public void onClick(View v) { choose(); } }));
    l.addView(Ui.button(this, "Install an APK file", field, ink, new View.OnClickListener() { public void onClick(View v) { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2); } }));
    l.addView(Ui.button(this, "Delete the space", 0, Ui.dark(this) ? 0xffff9488 : 0xffc1392b, new View.OnClickListener() { public void onClick(View v) { tell(new Intent().putExtra("op", "wipe")); } }));
  }

  private interface Pick { void on(LauncherActivityInfo a, View v); }
  private static void sort(List<LauncherActivityInfo> l) { Collections.sort(l, new Comparator<LauncherActivityInfo>() { public int compare(LauncherActivityInfo a, LauncherActivityInfo b) { return a.getLabel().toString().compareToIgnoreCase(b.getLabel().toString()); } }); }
  private void grid(LinearLayout into, List<LauncherActivityInfo> apps, boolean menu, final Pick p) {
    LinearLayout row = null; int cols = Math.max(3, getResources().getConfiguration().screenWidthDp / 96);
    for (int i = 0; i < apps.size() || i % cols != 0; i++) {
      if (i % cols == 0) { row = new LinearLayout(this); into.addView(row, new LinearLayout.LayoutParams(-1, -2)); }
      LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL); c.setPadding(2, Ui.dp(this, 10), 2, Ui.dp(this, 12)); row.addView(c, new LinearLayout.LayoutParams(0, -2, 1)); if (i >= apps.size()) continue;
      final LauncherActivityInfo a = apps.get(i); ImageView v = new ImageView(this); Drawable d = null; try { d = a.getIcon(0); } catch (RuntimeException ignored) {} v.setImageDrawable(d); c.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54)));
      TextView t = Ui.text(this, a.getLabel().toString(), 13, Ui.ink(this), false); t.setPadding(0, Ui.dp(this, 6), 0, 0); t.setGravity(Gravity.CENTER); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); c.addView(t);
      c.setContentDescription(a.getLabel()); c.setOnClickListener(new View.OnClickListener() { public void onClick(View w) { p.on(a, w); } });
      if (menu) c.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View w) { options(a); return true; } });
    }
  }
  private void options(final LauncherActivityInfo a) {
    new AlertDialog.Builder(this).setTitle(a.getLabel()).setItems(new String[]{"Permissions and storage", "Remove from the space"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { if (w == 0) la.startAppDetailsActivity(a.getComponentName(), a.getUser(), null, null); else tell(new Intent().putExtra("op", "remove").putExtra("pkg", a.getComponentName().getPackageName())); } }).show();
  }
  private void choose() {
    List<LauncherActivityInfo> l = new ArrayList<LauncherActivityInfo>(); Set<String> seen = new HashSet<String>(); seen.add(getPackageName()); for (LauncherActivityInfo a : la.getActivityList(null, Process.myUserHandle())) if (seen.add(a.getComponentName().getPackageName())) l.add(a); sort(l);
    ScrollView s = new ScrollView(this); LinearLayout c = Ui.column(this); s.addView(c); final AlertDialog d = new AlertDialog.Builder(this).setTitle("Copy which app?").setView(s).setNegativeButton("Cancel", null).create();
    grid(c, l, false, new Pick() { public void on(LauncherActivityInfo a, View v) { d.dismiss(); ApplicationInfo i = a.getApplicationInfo(); Intent t = new Intent().putExtra("pkg", i.packageName);
      if ((i.flags & ApplicationInfo.FLAG_SYSTEM) != 0) t.putExtra("op", "system"); else { List<String> p = new ArrayList<String>(); p.add(i.publicSourceDir); if (i.splitPublicSourceDirs != null) p.addAll(Arrays.asList(i.splitPublicSourceDirs)); t.putExtra("op", "clone").putExtra("paths", p.toArray(new String[0])); } tell(t); } }); d.show();
  }
  /** Only the copy inside the space answers this action, so Android carries it across. */
  private void tell(Intent i) { note = null; i.setAction(Admin.DO).addCategory(Intent.CATEGORY_DEFAULT); try { startActivity(i); } catch (ActivityNotFoundException e) { note = "The space did not answer. Wait a few seconds after making it, then try again."; draw(); } }

  @Override protected void onActivityResult(int c, int r, Intent d) {
    if (c == 1) note = r == RESULT_OK ? null : "The space was not made. If Android showed a message, that is the reason."; if (c == 2 && r == RESULT_OK && d != null && d.getData() != null) incoming = d.getData();
  }
  private void send(final Uri u) {
    final ProgressDialog p = ProgressDialog.show(this, null, "Reading the file…"); new Thread(new Runnable() { public void run() {
      File out = null; String err = null; boolean bundle = false;
      try { String n = "app.apk"; Cursor q = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null); if (q != null) { if (q.moveToFirst() && q.getString(0) != null) n = q.getString(0).toLowerCase(Locale.ROOT); q.close(); }
        if (!n.matches("(?s).*\\.(apk|apks|xapk|apkm)")) throw new IOException("Choose an APK, APKS or XAPK file."); bundle = !n.endsWith(".apk"); for (File f : Files.dir(HomeActivity.this).listFiles()) f.delete();
        out = new File(Files.dir(HomeActivity.this), System.currentTimeMillis() + ".apk"); InputStream in = getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(out); try { SpaceActivity.copy(in, o); } finally { o.close(); in.close(); }
      } catch (Exception e) { err = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "That file could not be read."; }
      final File f = out; final String m = err; final boolean many = bundle; runOnUiThread(new Runnable() { public void run() { try { p.dismiss(); } catch (RuntimeException ignored) {} if (m != null) { note = m; draw(); return; }
        Intent i = new Intent().putExtra("op", "install").putExtra("bundle", many).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(ClipData.newRawUri("", Files.uri(f))); tell(i); } }); } }).start();
  }
}
