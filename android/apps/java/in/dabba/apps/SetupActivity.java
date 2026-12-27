package in.dabba.apps;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Answers Android's questions while it creates the space. */
public class SetupActivity extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b); String a = getIntent().getAction();
    if ("android.app.action.GET_PROVISIONING_MODE".equals(a)) setResult(RESULT_OK, new Intent().putExtra("android.app.extra.PROVISIONING_MODE", 2 /* managed profile */)); else { Admin.setup(this); setResult(RESULT_OK); }
    finish();
  }
}
