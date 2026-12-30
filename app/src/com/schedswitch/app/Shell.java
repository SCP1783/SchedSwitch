package com.schedswitch.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Parcel;

import rikka.shizuku.Shizuku;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Shell {
    public static final String SWITCH = "/data/adb/modules/vm_tune/switch.sh";
    public static final String PUB_STATE = "/data/local/tmp/sched_state";
    public static final String PUB_DEADLINE = "/data/local/tmp/sched_deadline";
    public static final String PUB_CAP = "/data/local/tmp/sched_cap";
    private static final String SHELL_TUNE = "/data/local/tmp/schedswitch/shell_tune.sh";
    private static final String TOKEN = "com.schedswitch.app.IPrivilegedService";
    private static final int TRANSACT_EXEC = 1;
    private static final int TRANSACT_WRITE = 2;

    private static Context sCtx;
    private static Boolean sRoot;
    private static IBinder sShizukuBinder;
    private static long sLastBindTry = 0;

    public static void init(Context c) {
        if (c == null) return;
        if (sCtx == null) sCtx = c.getApplicationContext();
        Prefs.migrate(sCtx);
    }

    /** 二选一：Root 与 Shizuku 由用户选定其一；未选定时优先 Root，无 Root 才用 Shizuku。 */
    private static boolean useShizuku() {
        if (sCtx == null) return false;
        String m = Prefs.privMode(sCtx);
        if ("shizuku".equals(m)) return true;
        if ("root".equals(m)) return false;
        return !hasRoot();
    }

    public static String activeMode(Context c) {
        String m = Prefs.privMode(c);
        if ("shizuku".equals(m)) return shizukuGranted() ? "shizuku" : "";
        if ("root".equals(m)) return hasRoot() ? "root" : "";
        if (hasRoot()) return "root";
        return shizukuGranted() ? "shizuku" : "";
    }

    /** 有 Root 时只用 Root，完全不调用 Shizuku。 */
    public static boolean hasRoot() {
        if (sRoot == null) sRoot = su("id").contains("uid=0");
        return sRoot;
    }

    public static boolean shizukuAvailable() {
        try { return !Shizuku.isPreV11() && Shizuku.pingBinder(); }
        catch (Throwable t) { return false; }
    }

    public static boolean shizukuInstalled() {
        if (sCtx == null) return false;
        for (String p : new String[]{"moe.shizuku.privileged.api", "moe.shizuku.manager"}) {
            try { sCtx.getPackageManager().getPackageInfo(p, 0); return true; }
            catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean shizukuGranted() {
        try { return !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (Throwable t) { return false; }
    }

    public static void requestShizuku() {
        try { if (!Shizuku.isPreV11()) Shizuku.requestPermission(1001); }
        catch (Throwable ignored) {}
    }

    public static int shizukuUid() {
        try { return Shizuku.getUid(); }
        catch (Throwable t) { return -1; }
    }

    private static IBinder shizukuBinder() {
        if (sShizukuBinder != null && sShizukuBinder.isBinderAlive()) return sShizukuBinder;
        if (sCtx == null || !shizukuAvailable() || !shizukuGranted()) return null;
        long now = System.currentTimeMillis();
        if (now - sLastBindTry < 1500) return sShizukuBinder;
        sLastBindTry = now;
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(new ComponentName(sCtx, PrivilegedService.class))
                    .daemon(false).tag("schedswitch").processNameSuffix("sched").version(1);
            Shizuku.bindUserService(args, new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName n, IBinder b) { sShizukuBinder = b; latch.countDown(); }
                @Override public void onServiceDisconnected(ComponentName n) { sShizukuBinder = null; }
            });
            latch.await(5, TimeUnit.SECONDS);
        } catch (Throwable ignored) {}
        return sShizukuBinder;
    }

    public static String su(String cmd) {
        StringBuilder sb = new StringBuilder();
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            r.close();
            p.waitFor();
        } catch (Exception e) {
            sb.append("ERR:").append(e);
        }
        return sb.toString().trim();
    }

    private static String[] shizukuCall(int code, String a, String b) {
        IBinder binder = shizukuBinder();
        if (binder == null) return new String[]{"ERR:no-shizuku", "", "-1"};
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TOKEN);
            data.writeString(a);
            if (code == TRANSACT_WRITE) data.writeString(b);
            if (!binder.transact(code, data, reply, 0)) return new String[]{"ERR:transact", "", "-1"};
            if (code == TRANSACT_WRITE) return new String[]{"", "", String.valueOf(reply.readInt())};
            String out = reply.readString(), err = reply.readString();
            int rc = reply.readInt();
            return new String[]{out == null ? "" : out.trim(), err == null ? "" : err.trim(), String.valueOf(rc)};
        } catch (Throwable t) {
            return new String[]{"ERR:" + t, "", "-1"};
        } finally {
            data.recycle(); reply.recycle();
        }
    }

    /** 无 Root 时把随包提供的 shell 引擎写入 /data/local/tmp 并通过 Shizuku 执行。 */
    private static void ensureShellTune() {
        if (!useShizuku() || sCtx == null) return;
        String[] probe = shizukuCall(TRANSACT_EXEC, "grep -q sched_tune_v3 " + SHELL_TUNE + " 2>/dev/null && echo ok", "");
        if ("ok".equals(probe[0]) && "0".equals(probe[2])) return;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(sCtx.getAssets().open("shell_tune.sh"), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            shizukuCall(TRANSACT_WRITE, SHELL_TUNE, sb.toString());
        } catch (Throwable ignored) {}
    }

    public static String run(String cmd) {
        if (!useShizuku() && hasRoot()) return su(cmd);
        String[] res = shizukuCall(TRANSACT_EXEC, cmd, "");
        return "0".equals(res[2]) ? res[0] : ("ERR:shizuku:" + res[0] + res[1]);
    }

    private static String tuneCmd(String key, int seconds) {
        if (!useShizuku() && hasRoot()) return "sh " + SWITCH + " " + key + (seconds > 0 ? " " + seconds : "");
        ensureShellTune();
        return "sh " + SHELL_TUNE + " " + key + (seconds > 0 ? " " + seconds : "");
    }

    public static boolean switchProfile(String key) {
        return run(tuneCmd(key, 0)).contains("switched");
    }
    public static boolean switchTimer(String key, int seconds) {
        return run(tuneCmd(key, seconds)).contains("switched");
    }

    public static String readFile(String path) {
        try {
            File f = new File(path);
            if (!f.exists()) return "";
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f)));
            String s = r.readLine();
            r.close();
            return s == null ? "" : s.trim();
        } catch (Exception e) {
            return "";
        }
    }
    public static String readState() {
        String s = readFile(PUB_STATE);
        return Profiles.valid(s) ? s : "";
    }
    public static long readDeadlineSec() {
        try { return Long.parseLong(readFile(PUB_DEADLINE)); }
        catch (Exception e) { return 0; }
    }
    public static String readCapGhz() {
        try {
            long khz = Long.parseLong(readFile(PUB_CAP));
            if (khz > 0) return String.format(Locale.US, "%.2f", khz / 1000000.0);
        } catch (Exception ignored) {}
        return Profiles.maxGhz(Profiles.B);
    }
}
