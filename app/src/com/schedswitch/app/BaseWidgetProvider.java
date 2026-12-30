package com.schedswitch.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public abstract class BaseWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_SWITCH = "com.schedswitch.app.ACTION_SWITCH";
    public static final String ACTION_TIMER = "com.schedswitch.app.ACTION_TIMER";
    public static final String EXTRA_PROFILE = "profile";
    public static final String EXTRA_MINUTES = "minutes";

    protected abstract int type();

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Shell.init(c);
        for (int id : ids) m.updateAppWidget(id, WidgetRenderer.buildFor(c, type(), id));
        SchedulerService.ensure(c);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(c, m, id, newOptions);
        Shell.init(c);
        m.updateAppWidget(id, WidgetRenderer.buildFor(c, type(), id));
        SchedulerService.ensure(c);
    }

    @Override public void onEnabled(Context c) { SchedulerService.ensure(c); }
    @Override public void onDisabled(Context c) { SchedulerService.ensure(c); }
    @Override public void onDeleted(Context c, int[] ids) { SchedulerService.ensure(c); }

    private static void toast(final Context c, final int res) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                android.widget.Toast.makeText(c.getApplicationContext(), res, android.widget.Toast.LENGTH_LONG).show());
    }
    private static void toastMsg(final Context c, final String msg) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                android.widget.Toast.makeText(c.getApplicationContext(), msg, android.widget.Toast.LENGTH_LONG).show());
    }

    @Override public void onReceive(Context c, final Intent i) {
        super.onReceive(c, i);
        Shell.init(c);
        String a = i.getAction();
        if (ACTION_SWITCH.equals(a) || ACTION_TIMER.equals(a)) {
            final PendingResult pr = goAsync();
            final String prof = i.getStringExtra(EXTRA_PROFILE);
            final int mins = i.getIntExtra(EXTRA_MINUTES, 0);
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        if (ACTION_SWITCH.equals(a) && Profiles.valid(prof)) {
                            String caps = Shell.switchEx(prof, 0);
                            if (!caps.isEmpty()) {
                                Prefs.setProfile(c, prof);
                                Prefs.clearTimer(c);
                                String cm = Shell.switchCapsMsg(c, caps);
                                if (cm != null) toastMsg(c, cm);
                            } else {
                                toast(c, R.string.toast_tune_fail);
                            }
                        } else if (ACTION_TIMER.equals(a) && mins > 0) {
                            String caps = Shell.switchEx(Profiles.C, mins * 60);
                            if (!caps.isEmpty()) {
                                Prefs.setProfile(c, Profiles.C);
                                Prefs.setDeadlineMs(c, System.currentTimeMillis() + mins * 60000L);
                                Prefs.setTimerProfile(c, Profiles.C);
                                String cm = Shell.switchCapsMsg(c, caps);
                                if (cm != null) toastMsg(c, cm);
                            } else {
                                toast(c, R.string.toast_tune_fail);
                            }
                        }
                    } finally {
                        WidgetRenderer.refreshAll(c);
                        SchedulerService.ensure(c);
                        pr.finish();
                    }
                }
            }).start();
        }
    }
}
