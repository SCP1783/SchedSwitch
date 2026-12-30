package com.schedswitch.app;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class CustomTimeActivity extends Activity {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(ThemeUtil.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.dialog_time);
        ThemeUtil.apply(this);
        ThemeUtil.applyAlpha(this);
        final EditText et = (EditText) findViewById(R.id.etMinutes);
        TextView cancel = (TextView) findViewById(R.id.btnCancel);
        TextView ok = (TextView) findViewById(R.id.btnOk);
        cancel.setOnClickListener(v -> finish());
        ok.setOnClickListener(v -> {
            String s = et.getText().toString().trim();
            if (TextUtils.isEmpty(s)) { Toast.makeText(this, R.string.toast_time_invalid, Toast.LENGTH_SHORT).show(); return; }
            final int mins;
            try { mins = Integer.parseInt(s); } catch (Exception e) { Toast.makeText(this, R.string.toast_time_invalid, Toast.LENGTH_SHORT).show(); return; }
            if (mins < 1 || mins > 1440) { Toast.makeText(this, R.string.toast_time_invalid, Toast.LENGTH_SHORT).show(); return; }
            new Thread(() -> {
                final String caps = Shell.switchEx(Profiles.C, mins * 60);
                final String capMsg = caps.isEmpty() ? null : Shell.switchCapsMsg(this, caps);
                runOnUiThread(() -> {
                    if (caps.isEmpty()) {
                        Toast.makeText(this, R.string.toast_tune_fail, Toast.LENGTH_LONG).show();
                        return;
                    }
                    Prefs.setProfile(this, Profiles.C);
                    Prefs.setDeadlineMs(this, System.currentTimeMillis() + mins * 60000L);
                    Prefs.setTimerProfile(this, Profiles.C);
                    WidgetRenderer.refreshAll(this);
                    SchedulerService.ensure(this);
                    if (capMsg != null) Toast.makeText(this, capMsg, Toast.LENGTH_LONG).show();
                    else Toast.makeText(this, getString(R.string.toast_time_ok, mins), Toast.LENGTH_SHORT).show();
                    finish();
                });
            }).start();
        });
    }
}
