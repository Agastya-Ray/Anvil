package in.dabba.apps;

import android.content.*;
import android.content.pm.PackageInstaller;

public class InstallResult extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    SpaceActivity a = SpaceActivity.current; if (a == null) return; int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) { Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT); if (ask != null) a.startActivity(ask); return; }
    boolean rm = i.getBooleanExtra("remove", false); String why = String.valueOf(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
    if (s == PackageInstaller.STATUS_SUCCESS) a.say(rm ? "Removed from the space." : "Done. It is in the space now.", true);
    else if (s == PackageInstaller.STATUS_FAILURE_ABORTED) a.say(why.contains("VERIFICATION") ? "The phone's safety check (Play Protect) did not pass this app, or could not finish checking it. Nothing was installed." : "Nothing was changed. Android says: " + why, true);
    else if (s == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) a.say("This app is not made for this phone's Android version or processor.", true);
    else if (s == PackageInstaller.STATUS_FAILURE_CONFLICT) a.say("A different version is already in the space. Remove that one first.", true);
    else if (s == PackageInstaller.STATUS_FAILURE_STORAGE) a.say("There is not enough free storage on this phone.", true);
    else if (s == PackageInstaller.STATUS_FAILURE_BLOCKED) a.say("The phone blocked this app from being installed.", true);
    else a.say("Android refused this app: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), true);
  }
}
