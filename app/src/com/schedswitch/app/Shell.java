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
    public static final String PUB_CAPS = "/data/local/tmp/sched_caps";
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
        String[] probe = shizukuCall(TRANSACT_EXEC, "grep -q sched_tune_v4 " + SHELL_TUNE + " 2>/dev/null && echo ok", "");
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

    public static final String CAPS_ALL = "cpu=1 mem=1 io=1";
    private static String sCaps = "";

    /** 解析输出里的 cpu=/mem=/io= 标记，如 "switched to berserk cpu=1 mem=0 io=0"；没有则返回空串。 */
    public static String extractCaps(String out) {
        if (out == null) return "";
        String c = tok(out, "cpu"), m = tok(out, "mem"), io = tok(out, "io");
        if (c.isEmpty() || m.isEmpty() || io.isEmpty()) return "";
        return c + " " + m + " " + io;
    }
    private static String tok(String out, String key) {
        String k = key + "=";
        int i = out.indexOf(k);
        if (i < 0 || i + k.length() >= out.length()) return "";
        char v = out.charAt(i + k.length());
        if (v != '0' && v != '1') return "";
        return k + v;
    }
    public static boolean capOn(String caps, String key) {
        return caps != null && caps.contains(key + "=1");
    }
    public static boolean capsAllOn(String caps) {
        return capOn(caps, "cpu") && capOn(caps, "mem") && capOn(caps, "io");
    }
    public static boolean capsNoneOn(String caps) {
        return caps != null && !caps.isEmpty() && !capOn(caps, "cpu") && !capOn(caps, "mem") && !capOn(caps, "io");
    }

    /** 切换档位（可选定时），成功返回能力串 "cpu=1 mem=0 io=0"（Root 路径恒为全 1），失败返回空串。 */
    public static String switchEx(String key, int seconds) {
        String out = run(tuneCmd(key, seconds));
        String caps = extractCaps(out);
        if (!out.contains("switched")) {
            if (!caps.isEmpty()) sCaps = caps;
            return "";
        }
        if (caps.isEmpty()) caps = CAPS_ALL;
        sCaps = caps;
        return caps;
    }
    public static boolean switchProfile(String key) {
        return !switchEx(key, 0).isEmpty();
    }
    public static boolean switchTimer(String key, int seconds) {
        return !switchEx(key, seconds).isEmpty();
    }

    /** 探测当前身份可调的项（CPU / 内存 / IO），结果写入 sCaps 与偏好。 */
    public static String probeCaps(Context c) {
        String caps;
        if (!useShizuku() && hasRoot()) {
            caps = CAPS_ALL;
        } else {
            ensureShellTune();
            String out = run("sh " + SHELL_TUNE + " caps");
            caps = extractCaps(out);
            if (caps.isEmpty()) caps = extractCaps(readFile(PUB_CAPS));
        }
        if (!caps.isEmpty()) {
            sCaps = caps;
            if (c != null) Prefs.setTuneCaps(c, caps);
        }
        return caps;
    }
    public static String lastCaps(Context c) {
        if (!sCaps.isEmpty()) return sCaps;
        String p = c == null ? "" : Prefs.tuneCaps(c);
        if (p != null && !p.isEmpty()) sCaps = p;
        return sCaps;
    }
    private static String names(Context c, boolean cpu, boolean mem, boolean io, boolean on) {
        String sep = c.getString(R.string.cap_sep);
        StringBuilder sb = new StringBuilder();
        if (cpu == on) addName(sb, c.getString(R.string.cap_name_cpu), sep);
        if (mem == on) addName(sb, c.getString(R.string.cap_name_mem), sep);
        if (io == on) addName(sb, c.getString(R.string.cap_name_io), sep);
        return sb.toString();
    }
    private static void addName(StringBuilder sb, String n, String sep) {
        if (sb.length() > 0) sb.append(sep);
        sb.append(n);
    }
    /** 能力摘要：全部可调 / 部分可调 / 全部不可调；未知（空串）返回空串。 */
    public static String capsSummary(Context c, String caps) {
        if (caps == null || caps.isEmpty()) return "";
        if (capsAllOn(caps)) return c.getString(R.string.caps_all_ok);
        boolean cpu = capOn(caps, "cpu"), mem = capOn(caps, "mem"), io = capOn(caps, "io");
        if (!cpu && !mem && !io) return c.getString(R.string.caps_none);
        return c.getString(R.string.caps_partial, names(c, cpu, mem, io, true), names(c, cpu, mem, io, false));
    }
    /** 切换成功后的提示文案：全部可调返回 null；部分可调返回部分提示；全部不可调返回失败提示。 */
    public static String switchCapsMsg(Context c, String caps) {
        if (caps == null || caps.isEmpty() || capsAllOn(caps)) return null;
        boolean cpu = capOn(caps, "cpu"), mem = capOn(caps, "mem"), io = capOn(caps, "io");
        if (!cpu && !mem && !io) return c.getString(R.string.toast_tune_fail);
        return c.getString(R.string.toast_caps_partial, names(c, cpu, mem, io, true), names(c, cpu, mem, io, false));
    }
    /** 切换成功后的异步提示（非主线程入口用）。 */
    public static void notifySwitchCaps(final Context c, final String caps) {
        if (c == null) return;
        final String msg = switchCapsMsg(c, caps);
        if (msg == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                android.widget.Toast.makeText(c.getApplicationContext(), msg, android.widget.Toast.LENGTH_LONG).show());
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
