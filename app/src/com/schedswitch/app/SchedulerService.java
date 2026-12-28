package com.schedswitch.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class SchedulerService extends Service {
    private static final String CH = "sched";
    private static final String CH_HIDDEN = "sched_hidden";
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean screenOn = true;
    private String lastState = "";
    private long lastDeadline = -1;
    private int tickCount = 0;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (screenOn) {
                try {
                    String st = Shell.readState();
                    long dl = Shell.readDeadlineSec() * 1000L;
                    if (!st.equals(lastState) || dl != lastDeadline) {
                        lastState = st;
                        lastDeadline = dl;
                        if (Profiles.valid(st)) Prefs.setProfile(SchedulerService.this, st);
                        if (dl > 0) Prefs.setDeadlineMs(SchedulerService.this, dl); else Prefs.clearTimer(SchedulerService.this);
                    }
                    if ("shizuku".equals(Shell.activeMode(SchedulerService.this)) && (tickCount++ % 5 == 0)) {
                        if (dl > 0 && System.currentTimeMillis() >= dl) Shell.switchProfile(Profiles.B);
                        else Shell.run("sh /data/local/tmp/schedswitch/shell_tune.sh tick");
                    }
                    WidgetRenderer.refreshAll(SchedulerService.this);
                } catch (Exception ignored) {}
            }
            h.postDelayed(this, 2000);
        }
    };

    private final BroadcastReceiver screenRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) screenOn = false;
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) screenOn = true;
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        Shell.init(this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CH, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        NotificationChannel hid = new NotificationChannel(CH_HIDDEN, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_MIN);
        hid.setShowBadge(false);
        hid.setSound(null, null);
        hid.enableVibration(false);
        hid.setShowBadge(false);
        nm.createNotificationChannel(hid);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenRx, f);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        boolean hide = Prefs.hideBg(this);
        Notification n = new Notification.Builder(this, hide ? CH_HIDDEN : CH)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(getString(R.string.notif_text))
                .setOngoing(true)
                .setShowWhen(false)
                .setSound(null).setVibrate(null).setDefaults(0)
                .build();
        startForeground(1, n);
        h.removeCallbacks(tick);
        h.post(tick);
        if (!hasLiveWidget(this)) stopSelf();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        h.removeCallbacks(tick);
        try { unregisterReceiver(screenRx); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    public static boolean hasLiveWidget(Context c) {
        AppWidgetManager awm = AppWidgetManager.getInstance(c);
        Class<?>[] cs = {Widget4x1.class, Widget2x2.class, Widget2x2V.class, Widget4x2.class};
        for (Class<?> k : cs) {
            int[] ids = awm.getAppWidgetIds(new ComponentName(c, k));
            if (ids != null && ids.length > 0) return true;
        }
        return false;
    }

    public static void ensure(Context c) {
        if (hasLiveWidget(c)) {
            try { c.startForegroundService(new Intent(c, SchedulerService.class)); } catch (Exception ignored) {}
        } else {
            try { c.stopService(new Intent(c, SchedulerService.class)); } catch (Exception ignored) {}
        }
    }
}
