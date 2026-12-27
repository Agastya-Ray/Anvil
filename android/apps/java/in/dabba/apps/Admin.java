package in.dabba.apps;

import android.app.admin.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.UserManager;

/** Owns the separate space. Its only powers are over that space, never over the rest of the phone. */
public class Admin extends DeviceAdminReceiver {
  static final String DO = "in.dabba.apps.DO";
  static ComponentName me(Context c) { return new ComponentName(c, Admin.class); }
  static DevicePolicyManager dpm(Context c) { return (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE); }
  static boolean inSpace(Context c) { return dpm(c).isProfileOwnerApp(c.getPackageName()); }
  @Override public void onProfileProvisioningComplete(Context c, Intent i) { setup(c); }

  static void setup(Context c) {
    if (!inSpace(c)) return; DevicePolicyManager d = dpm(c); ComponentName a = me(c); PackageManager pm = c.getPackageManager();
    pm.setComponentEnabledSetting(new ComponentName(c, SpaceActivity.class), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
    pm.setComponentEnabledSetting(new ComponentName(c, HomeActivity.class), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
    IntentFilter f = new IntentFilter(DO); f.addCategory(Intent.CATEGORY_DEFAULT); d.clearCrossProfileIntentFilters(a); d.addCrossProfileIntentFilter(a, f, DevicePolicyManager.FLAG_MANAGED_CAN_ACCESS_PARENT); // despite its name: lets the space answer requests sent from the main side
    d.clearUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES); d.setProfileName(a, "Dabba");
    for (String p : new String[]{"com.google.android.gms", "com.google.android.gsf", "com.android.vending"}) try { d.enableSystemApp(a, p); } catch (RuntimeException absent) { /* phone without Google Play */ }
    d.setProfileEnabled(a);
  }
}
