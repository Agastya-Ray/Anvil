package in.dabba.apps;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.zip.*;

/** Runs inside the space and does what the main side asks. Android still asks the person before every install or removal. */
public class SpaceActivity extends Activity {
  static SpaceActivity current; private TextView msg; private Button done; private boolean waiting;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b); current = this; Ui.bars(this, 0); LinearLayout l = Ui.column(this); l.setGravity(Gravity.CENTER); setContentView(l); msg = Ui.text(this, "Working…", 19, Ui.ink(this), true); msg.setGravity(Gravity.CENTER); l.addView(msg);
    done = Ui.button(this, "Done", Ui.ink(this), Ui.dark(this) ? 0xff131c22 : 0xffeef3f4, new View.OnClickListener() { public void onClick(View v) { finish(); } }); done.setVisibility(View.GONE); l.addView(done);
    if (!Admin.inSpace(this)) { finish(); return; } if (b != null) { finish(); return; } final Intent i = getIntent(); String op = String.valueOf(i.getStringExtra("op"));
    if (op.equals("install") || op.equals("clone")) begin();
    else if (op.equals("system")) { try { Admin.dpm(this).enableSystemApp(Admin.me(this), i.getStringExtra("pkg")); say("Done. It is in the space now.", true); } catch (RuntimeException e) { say("The phone does not allow a second copy of this app.", true); } }
    else if (op.equals("remove")) { say("Removing…", false); getPackageManager().getPackageInstaller().uninstall(i.getStringExtra("pkg"), result(1, true)); }
    else if (op.equals("wipe")) new AlertDialog.Builder(this).setMessage("Delete the space and every app and file in it? This cannot be undone.").setCancelable(false).setNegativeButton("Keep it", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { finish(); } }).setPositiveButton("Delete", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { Admin.dpm(SpaceActivity.this).wipeData(0); } }).show();
    else finish();
  }
  /** Android wants a one-time OK before an app may install others, so ask for that first and then carry on. */
  private void begin() {
    if (canInstall()) { say("Copying into the space…", false); new Thread(new Runnable() { public void run() { try { install(getIntent()); } catch (final Exception e) { post(e.getMessage() == null ? "That file could not be read." : e.getMessage()); } } }).start(); return; }
    say("Allow Dabba Apps to install apps in the space. You only do this once.", true); done.setText("Open settings"); done.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startActivityForResult(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + getPackageName())), 1); } });
  }
  private boolean canInstall() { try { return (Boolean) android.content.pm.PackageManager.class.getMethod("canRequestPackageInstalls").invoke(getPackageManager()); } catch (Exception e) { return true; } }
  @Override protected void onActivityResult(int c, int r, Intent d) { if (c == 1 && canInstall()) { done.setText("Done"); done.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } }); begin(); } }
  @Override protected void onDestroy() { if (current == this) current = null; super.onDestroy(); }
  void say(String s, boolean end) { msg.setText(s); done.setVisibility(end ? View.VISIBLE : View.GONE); }
  private void post(final String s) { runOnUiThread(new Runnable() { public void run() { say(s, true); } }); }
  private IntentSender result(int id, boolean remove) { return PendingIntent.getBroadcast(this, id, new Intent(this, InstallResult.class).setAction("r" + id).putExtra("remove", remove), PendingIntent.FLAG_UPDATE_CURRENT | 0x02000000 /* mutable: the installer adds its answer */).getIntentSender(); }

  private void install(Intent i) throws Exception {
    PackageInstaller pi = getPackageManager().getPackageInstaller(); int id = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)); PackageInstaller.Session s = pi.openSession(id); boolean ok = false;
    try {
      int n = 0; String[] paths = i.getStringArrayExtra("paths");
      if (paths != null) for (String p : paths) { InputStream in; try { in = new FileInputStream(p); } catch (IOException e) { throw new Exception("This phone does not let one app copy another. Install it in the space from its APK or from Play Store."); } write(s, n++ + ".apk", in, new File(p).length()); }
      else { ClipData c = i.getClipData(); if (c == null) throw new Exception("No file arrived."); Uri u = c.getItemAt(0).getUri(); InputStream in = getContentResolver().openInputStream(u);
        if (i.getBooleanExtra("bundle", false)) { ZipInputStream z = new ZipInputStream(new BufferedInputStream(in)); ZipEntry e; try { while ((e = z.getNextEntry()) != null) if (e.getName().endsWith(".apk")) { OutputStream o = s.openWrite(n++ + ".apk", 0, -1); copy(z, o); s.fsync(o); o.close(); } } finally { z.close(); } if (n == 0) throw new Exception("There is no app inside that file."); }
        else write(s, n++ + ".apk", in, -1); }
      ok = true; post2("Waiting for your OK…"); s.commit(result(id, false));
    } finally { if (!ok) s.abandon(); s.close(); }
  }
  private void post2(final String t) { runOnUiThread(new Runnable() { public void run() { say(t, false); } }); }
  private static void write(PackageInstaller.Session s, String name, InputStream in, long size) throws IOException { try { OutputStream o = s.openWrite(name, 0, size); copy(in, o); s.fsync(o); o.close(); } finally { in.close(); } }
  static void copy(InputStream in, OutputStream o) throws IOException { byte[] b = new byte[65536]; int r; while ((r = in.read(b)) > 0) o.write(b, 0, r); }
}
