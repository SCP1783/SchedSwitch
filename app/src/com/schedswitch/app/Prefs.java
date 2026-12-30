package com.schedswitch.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.HashSet;
import java.util.Set;

public final class Prefs {
    private static final String N = "sched";
    public static SharedPreferences sp(Context c) { return c.getSharedPreferences(N, 0); }

    /** 一次性迁移旧档位键：conservative → performance(A)，performance → berserk(C)。 */
    public static void migrate(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("keys_v2", false)) return;
        SharedPreferences.Editor e = p.edit();
        String pr = p.getString("profile", "");
        if ("conservative".equals(pr)) e.putString("profile", Profiles.A);
        else if ("performance".equals(pr)) e.putString("profile", Profiles.C);
        String tp = p.getString("timer_profile", "");
        if ("conservative".equals(tp)) e.putString("timer_profile", Profiles.A);
        else if ("performance".equals(tp)) e.putString("timer_profile", Profiles.C);
        e.putBoolean("keys_v2", true).apply();
    }

    public static String profile(Context c) { return sp(c).getString("profile", Profiles.B); }
    public static void setProfile(Context c, String p) { sp(c).edit().putString("profile", p).apply(); }
    public static Set<String> selected(Context c) { return new HashSet<String>(sp(c).getStringSet("selected", new HashSet<String>())); }
    public static void setSelected(Context c, Set<String> s) { sp(c).edit().putStringSet("selected", new HashSet<String>(s)).apply(); }
    public static boolean showSystem(Context c) { return sp(c).getBoolean("show_system", false); }
    public static void setShowSystem(Context c, boolean b) { sp(c).edit().putBoolean("show_system", b).apply(); }
    public static Set<String> hidden(Context c) { return new HashSet<String>(sp(c).getStringSet("hidden", new HashSet<String>())); }
    public static void setHidden(Context c, Set<String> s) { sp(c).edit().putStringSet("hidden", new HashSet<String>(s)).apply(); }
    public static boolean autoMode(Context c) { return sp(c).getBoolean("auto_mode", true); }
    public static void setAutoMode(Context c, boolean b) { sp(c).edit().putBoolean("auto_mode", b).apply(); }
    public static String activeFilter(Context c) { return sp(c).getString("active_filter", ""); }
    public static void setActiveFilter(Context c, String id) { sp(c).edit().putString("active_filter", id == null ? "" : id).apply(); }
    public static JSONArray filters(Context c) {
        try { return new JSONArray(sp(c).getString("filters", "[]")); } catch (Exception e) { return new JSONArray(); }
    }
    public static void setFilters(Context c, JSONArray a) { sp(c).edit().putString("filters", a.toString()).apply(); }
    public static long deadlineMs(Context c) { return sp(c).getLong("deadline_ms", 0L); }
    public static void setDeadlineMs(Context c, long d) { sp(c).edit().putLong("deadline_ms", d).apply(); }
    public static void clearTimer(Context c) { sp(c).edit().putLong("deadline_ms", 0L).putString("timer_profile", "").apply(); }
    public static String timerProfile(Context c) { return sp(c).getString("timer_profile", ""); }
    public static void setTimerProfile(Context c, String p) { sp(c).edit().putString("timer_profile", p).apply(); }

    public static String theme(Context c) { return sp(c).getString("theme", "system"); }
    public static void setTheme(Context c, String v) { sp(c).edit().putString("theme", v).apply(); }
    public static String lang(Context c) { return sp(c).getString("lang", "system"); }
    public static void setLang(Context c, String v) { sp(c).edit().putString("lang", v).apply(); }
    public static String sortMode(Context c) { return sp(c).getString("sort_mode", "name_asc"); }
    public static void setSortMode(Context c, String m) { sp(c).edit().putString("sort_mode", m == null ? "name_asc" : m).apply(); }
    public static boolean dyn(Context c) { return sp(c).getBoolean("dyn", false); }
    public static int dynAccent(Context c) { return sp(c).getInt("dyn_accent", 0); }
    public static void setDyn(Context c, boolean on, int accent) { sp(c).edit().putBoolean("dyn", on).putInt("dyn_accent", accent).apply(); }
    public static String bgPath(Context c) { return sp(c).getString("bg_path", ""); }
    public static void setBgPath(Context c, String p) { sp(c).edit().putString("bg_path", p == null ? "" : p).apply(); }
    public static String bgMode(Context c) { return sp(c).getString("bg_mode", "crop"); }
    public static void setBgMode(Context c, String m) { sp(c).edit().putString("bg_mode", m == null ? "crop" : m).apply(); }
    public static boolean hideBg(Context c) { return sp(c).getBoolean("hide_bg", false); }
    public static void setHideBg(Context c, boolean b) { sp(c).edit().putBoolean("hide_bg", b).apply(); }
    public static boolean manualAuto(Context c) { return sp(c).getBoolean("manual_auto", false); }
    public static void setManualAuto(Context c, boolean b) { sp(c).edit().putBoolean("manual_auto", b).apply(); }
    public static boolean manualLock(Context c) { return sp(c).getBoolean("manual_lock", false); }
    public static void setManualLock(Context c, boolean b) { sp(c).edit().putBoolean("manual_lock", b).apply(); }

    public static String tuneCaps(Context c) { return sp(c).getString("tune_caps", ""); }
    public static void setTuneCaps(Context c, String v) { sp(c).edit().putString("tune_caps", v == null ? "" : v).apply(); }

    public static String privMode(Context c) { return sp(c).getString("priv_mode", ""); }
    public static void setPrivMode(Context c, String m) { sp(c).edit().putString("priv_mode", m == null ? "" : m).apply(); }

    private static String tk(Context c) { return ThemeUtil.isDark(c) ? "dark" : "light"; }

    public static float alpha(Context c) { return sp(c).getFloat("alpha_" + tk(c), sp(c).getFloat("alpha", 1f)); }
    public static void setAlpha(Context c, float a) { sp(c).edit().putFloat("alpha_" + tk(c), a).apply(); }
    public static float widgetAlpha(Context c) { return sp(c).getFloat("widget_alpha_" + tk(c), sp(c).getFloat("widget_alpha", 1f)); }
    public static void setWidgetAlpha(Context c, float a) { sp(c).edit().putFloat("widget_alpha_" + tk(c), a).apply(); }
    public static boolean btnAlphaOn(Context c) { return sp(c).getBoolean("btn_alpha_on_" + tk(c), sp(c).getBoolean("btn_alpha_on", true)); }
    public static void setBtnAlphaOn(Context c, boolean b) { sp(c).edit().putBoolean("btn_alpha_on_" + tk(c), b).apply(); }
    public static boolean widgetAlphaOn(Context c) { return sp(c).getBoolean("widget_alpha_on_" + tk(c), sp(c).getBoolean("widget_alpha_on", true)); }
    public static void setWidgetAlphaOn(Context c, boolean b) { sp(c).edit().putBoolean("widget_alpha_on_" + tk(c), b).apply(); }
    public static boolean glassOn(Context c) { return sp(c).getBoolean("glass_on_" + tk(c), sp(c).getBoolean("glass_on", false)); }
    public static void setGlassOn(Context c, boolean b) { sp(c).edit().putBoolean("glass_on_" + tk(c), b).apply(); }
    public static int glassStrength(Context c) { return sp(c).getInt("glass_strength", 50); }
    public static void setGlassStrength(Context c, int v) { sp(c).edit().putInt("glass_strength", v).apply(); }
    public static boolean btnGlassOn(Context c) { return sp(c).getBoolean("btn_glass_on_" + tk(c), sp(c).getBoolean("btn_glass_on", false)); }
    public static void setBtnGlassOn(Context c, boolean b) { sp(c).edit().putBoolean("btn_glass_on_" + tk(c), b).apply(); }
    public static int btnGlassStrength(Context c) { return sp(c).getInt("btn_glass_strength", 50); }
    public static void setBtnGlassStrength(Context c, int v) { sp(c).edit().putInt("btn_glass_strength", v).apply(); }

    public static float effectiveAlpha(Context c) { return btnAlphaOn(c) ? alpha(c) : 1f; }
    public static float effectiveWidgetAlpha(Context c) { return widgetAlphaOn(c) ? widgetAlpha(c) : 1f; }
}
