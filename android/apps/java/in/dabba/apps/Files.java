package in.dabba.apps;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

/** Hands picked install files to the space, read-only and only when granted. */
public class Files extends ContentProvider {
  static File dir(Context c) { File f = new File(c.getCacheDir(), "in"); f.mkdirs(); return f; }
  static Uri uri(File f) { return new Uri.Builder().scheme("content").authority("in.dabba.apps.files").appendPath(f.getName()).build(); }
  @Override public boolean onCreate() { return true; }
  @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    String n = u.getLastPathSegment(); if (n == null || !n.matches("[0-9]+\\.[a-z]+") || !"r".equals(mode)) throw new FileNotFoundException(); return ParcelFileDescriptor.open(new File(dir(getContext()), n), ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return new MatrixCursor(new String[]{"_display_name"}); }
  @Override public String getType(Uri u) { return "application/octet-stream"; }
  @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
