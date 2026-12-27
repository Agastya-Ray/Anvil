package in.dabba.apps;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** A few shared pieces so both screens look like one app. */
final class Ui {
  static boolean dark(Context c) { return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; }
  static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
  static int ink(Context c) { return dark(c) ? 0xffeaf1f2 : 0xff17242e; }
  static int soft(Context c) { return dark(c) ? 0xff9fb1b8 : 0xff53646e; }
  static void bars(Activity a, int top) { int g = dark(a) ? 0xff131c22 : 0xffeef3f4; a.getWindow().setStatusBarColor(top == 0 ? g : top); a.getWindow().setNavigationBarColor(g); a.getWindow().getDecorView().setSystemUiVisibility(dark(a) ? 0 : (top == 0 ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0) | 0x10); }
  static LinearLayout column(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(c, 20), dp(c, 20), dp(c, 20), dp(c, 24)); return l; }
  static TextView text(Context c, String s, float sp, int color, boolean bold) { TextView t = new TextView(c); t.setText(s); t.setTextSize(sp); t.setTextColor(color); if (bold) t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD)); t.setPadding(0, 0, 0, dp(c, 10)); return t; }
  static Button button(Context c, String s, int bg, int fg, View.OnClickListener l) {
    Button b = new Button(c); b.setText(s); b.setAllCaps(false); b.setTextSize(17); b.setTextColor(fg); GradientDrawable g = new GradientDrawable(); g.setColor(bg); g.setCornerRadius(dp(c, 14)); b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), g, null)); b.setStateListAnimator(null); b.setMinHeight(dp(c, 52)); b.setOnClickListener(l);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(c, 8); b.setLayoutParams(p); return b;
  }
}
