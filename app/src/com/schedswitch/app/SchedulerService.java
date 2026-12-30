package com.schedswitch.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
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
import android.widget.RemoteViews;

import java.util.Locale;

public class SchedulerService extends Service {
    private static final String CH = "sched";
    private static final String CH_HIDDEN = "sched_hidden";
    private static final int NOTIF_ID = 1;
    private static final int[] N_BTNS = {R.id.btnNA, R.id.btnNB, R.id.btnNC, R.id.btnND};
    private final Handler h = new Handler(Looper.getMainLooper());
    private NotificationManager nm;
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
                    String cur = Profiles.valid(st) ? st : Prefs.profile(SchedulerService.this);
                    if (nm != null) nm.notify(NOTIF_ID, buildNotification(cur));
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
        nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CH, Lang.wrap(this).getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        NotificationChannel hid = new NotificationChannel(CH_HIDDEN, Lang.wrap(this).getString(R.string.notif_channel), NotificationManager.IMPORTANCE_MIN);
        hid.setShowBadge(false);
        hid.setSound(null, null);
        hid.enableVibration(false);
        nm.createNotificationChannel(hid);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenRx, f);
    }

    private PendingIntent switchPi(String key, int req) {
        Intent i = new Intent(this, NotificationActionReceiver.class)
                .setAction(NotificationActionReceiver.ACTION)
                .putExtra(NotificationActionReceiver.EXTRA_PROFILE, key);
        return PendingIntent.getBroadcast(this, req, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification(String profile) {
        if (!Profiles.valid(profile)) profile = Profiles.B;
        boolean hide = Prefs.hideBg(this);
        Context lc = Lang.wrap(this);
        RemoteViews rv = new RemoteViews(getPackageName(), R.layout.notification_sched);
        RemoteViews rvSmall = new RemoteViews(getPackageName(), R.layout.notification_sched_compact);
        rv.setTextViewText(R.id.tvNTitle, lc.getString(R.string.app_name));
        rvSmall.setTextViewText(R.id.tvNTitle, lc.getString(R.string.app_name));
        int[] nLbl = {R.string.notif_a, R.string.notif_b, R.string.notif_c, R.string.notif_d};

        String cap = Shell.readCapGhz();
        String cur = WidgetRenderer.readCpuCurGhz();
        String curTxt = "--".equals(cur) ? "--" : cur + "G";
        rv.setTextViewText(R.id.tvNCpu, lc.getString(R.string.notif_cpu_fmt, curTxt, cap + "G"));

        double[] mem = WidgetRenderer.readMem(this);
        double used = mem[0], total = mem[0] + mem[1];
        if (total > 0) {
            rv.setTextViewText(R.id.tvNMem, lc.getString(R.string.notif_mem_fmt,
                    String.format(Locale.US, "%.1f", used) + "G",
                    String.format(Locale.US, "%.1f", total) + "G"));
        } else {
            rv.setTextViewText(R.id.tvNMem, lc.getString(R.string.notif_mem_fmt, "--", "--"));
        }

        int load = WidgetRenderer.readLoadPct();
        int temp = WidgetRenderer.readTempC();
        String envTxt = lc.getString(R.string.notif_env_fmt, load, temp);
        rv.setTextViewText(R.id.tvNEnv, envTxt);
        rvSmall.setTextViewText(R.id.tvNEnv, envTxt);
        rvSmall.setTextViewText(R.id.tvNHint, lc.getString(R.string.notif_hint_expand));

        int txtColor = getColor(R.color.notif_text);
        int selText = getColor(R.color.notif_btn_sel_text);
        for (int i = 0; i < 4; i++) {
            boolean sel = Profiles.KEYS[i].equals(profile);
            rv.setInt(N_BTNS[i], "setBackgroundResource", sel ? R.drawable.bg_notif_btn_sel : R.drawable.bg_notif_btn);
            rv.setTextViewText(N_BTNS[i], lc.getString(nLbl[i]));
            rv.setTextColor(N_BTNS[i], sel ? selText : txtColor);
            rv.setOnClickPendingIntent(N_BTNS[i], switchPi(Profiles.KEYS[i], 100 + i));
        }

        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        rvSmall.setOnClickPendingIntent(R.id.nCompactRoot, contentPi);
        return new Notification.Builder(this, hide ? CH_HIDDEN : CH)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(lc.getString(R.string.notif_title))
                .setContentText(lc.getString(R.string.notif_text))
                .setOngoing(true)
                .setShowWhen(false)
                .setSound(null).setVibrate(null).setDefaults(0)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentPi)
                .setCustomContentView(rvSmall)
                .setCustomBigContentView(rv)
                .build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String p = Shell.readState();
        if (!Profiles.valid(p)) p = Prefs.profile(this);
        if (!Profiles.valid(p)) p = Profiles.B;
        startForeground(NOTIF_ID, buildNotification(p));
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
