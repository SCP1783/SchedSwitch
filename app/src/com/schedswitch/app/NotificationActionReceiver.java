package com.schedswitch.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles notification profile buttons (A/B/C/D) asynchronously. */
public class NotificationActionReceiver extends BroadcastReceiver {
    public static final String ACTION = "com.schedswitch.app.ACTION_NOTIF_SWITCH";
    public static final String EXTRA_PROFILE = "profile";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        final String p = intent.getStringExtra(EXTRA_PROFILE);
        if (!Profiles.valid(p)) return;
        final Context app = context.getApplicationContext();
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                Shell.init(app);
                String caps = Shell.switchEx(p, 0);
                if (caps.isEmpty()) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                            android.widget.Toast.makeText(app, R.string.toast_tune_fail, android.widget.Toast.LENGTH_LONG).show());
                } else {
                    Shell.notifySwitchCaps(app, caps);
                }
                try {
                    Intent r = new Intent(app, SchedulerService.class).setAction("refresh");
                    app.startService(r);
                } catch (Throwable ignored) {}
            } catch (Throwable ignored) {
            } finally {
                try { pr.finish(); } catch (Throwable ignored) {}
            }
        }).start();
    }
}
