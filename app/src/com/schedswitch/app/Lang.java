package com.schedswitch.app;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import java.util.Locale;

public final class Lang {
    public static Context wrap(Context base) {
        String p = Prefs.lang(base);
        Locale loc = null;
        if ("zh-CN".equals(p)) loc = Locale.SIMPLIFIED_CHINESE;
        else if ("en".equals(p)) loc = Locale.US;
        else {
            // 跟随系统：仅当系统为简体中文时用简体，其余一律 English
            Locale sys = null;
            if (Build.VERSION.SDK_INT >= 24) {
                try { sys = base.getResources().getConfiguration().getLocales().get(0); }
                catch (Exception ignored) {}
            }
            if (sys == null) sys = base.getResources().getConfiguration().locale;
            if (isSimplifiedChinese(sys)) loc = Locale.SIMPLIFIED_CHINESE;
            else loc = Locale.US;
        }
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(loc);
        return base.createConfigurationContext(c);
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
