package com.schedswitch.app;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import java.util.Locale;

public final class Lang {
    public static Context wrap(Context base) {
        Locale loc = desiredSimplified(base) ? Locale.SIMPLIFIED_CHINESE : Locale.US;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(loc);
        return base.createConfigurationContext(c);
    }

    /** 按软件内语言设置判断是否应使用简体中文（跟随系统时仅系统简体中文算简体，其余 English）。 */
    public static boolean desiredSimplified(Context base) {
        String p = Prefs.lang(base);
        if ("zh-CN".equals(p)) return true;
        if ("en".equals(p)) return false;
        Locale sys = null;
        if (Build.VERSION.SDK_INT >= 24) {
            try { sys = base.getResources().getConfiguration().getLocales().get(0); }
            catch (Exception ignored) {}
        }
        if (sys == null) sys = base.getResources().getConfiguration().locale;
        return isSimplifiedChinese(sys);
    }

    /** 按软件内语言切换桌面图标入口（activity-alias）：简体用「调度切换」，否则用 SchedSwitch。 */
    public static void syncLauncherIcon(Context c) {
        try {
            boolean zh = desiredSimplified(c);
            android.content.pm.PackageManager pm = c.getPackageManager();
            String pkg = c.getPackageName();
            android.content.ComponentName zhC = new android.content.ComponentName(pkg, pkg + ".LauncherZh");
            android.content.ComponentName enC = new android.content.ComponentName(pkg, pkg + ".LauncherEn");
            int zs = pm.getComponentEnabledSetting(zhC);
            int es = pm.getComponentEnabledSetting(enC);
            boolean zOn = zs == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    || zs == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            boolean eOn = es == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            if (zh) {
                if (!(zOn && !eOn)) {
                    pm.setComponentEnabledSetting(zhC, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                    pm.setComponentEnabledSetting(enC, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                }
            } else {
                if (!(eOn && !zOn)) {
                    pm.setComponentEnabledSetting(enC, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                    pm.setComponentEnabledSetting(zhC, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isSimplifiedChinese(Locale l) {
        if (l == null) return false;
        if (!"zh".equals(l.getLanguage())) return false;
        String script = Build.VERSION.SDK_INT >= 21 ? l.getScript() : "";
        String country = l.getCountry();
        if ("Hant".equalsIgnoreCase(script)) return false;
        if ("Hans".equalsIgnoreCase(script) || "CN".equalsIgnoreCase(country) || "SG".equalsIgnoreCase(country)) return true;
        // 未标明地区/文字的 zh 通常按简体处理
        return script.isEmpty() && country.isEmpty();
    }
}
