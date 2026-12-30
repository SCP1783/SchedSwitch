package com.schedswitch.app;

import android.app.ActivityManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.RemoteViews;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

public final class WidgetRenderer {
    public static final int T_4X1 = 1, T_2X2 = 2, T_2X2V = 3, T_4X2 = 4;
    private static final int[] BTN_BOX = {R.id.btnA, R.id.btnB, R.id.btnC, R.id.btnD};
    private static final int[] BTN_LBL = {R.id.lblA, R.id.lblB, R.id.lblC, R.id.lblD};
    private static final int[] BTN_BG = {R.id.bgA, R.id.bgB, R.id.bgC, R.id.bgD};
    private static final int[] CHIP_BOX = {R.id.chipT15, R.id.chipT30, R.id.chipT60, R.id.chipTcustom};
    private static final int[] CHIP_LBL = {R.id.lblT15, R.id.lblT30, R.id.lblT60, R.id.lblTcustom};
    private static final int[] CHIP_BG = {R.id.bgT15, R.id.bgT30, R.id.bgT60, R.id.bgTcustom};
    private static final int L_ACCENT = 0xFF0D84FF, D_ACCENT = 0xFF4C9AFF;
    private static final int L_ACCENT2 = 0xFF7C4DFF, D_ACCENT2 = 0xFFB39DFF;
    private static final int LIQUID_STRENGTH_PCT = 75;
    private static int ga(float a) { return Math.max(0, Math.min(255, Math.round(a * 255f))); }

    private static final java.util.LinkedHashMap<String, Bitmap> sCardCache = new java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> eldest) { return size() > 8; }
    };
    private static final java.util.LinkedHashMap<String, Bitmap> sShapeCache = new java.util.LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> eldest) { return size() > 96; }
    };

    public static Class<?> providerClass(int type) {
        if (type == T_4X1) return Widget4x1.class;
        if (type == T_2X2) return Widget2x2.class;
        if (type == T_2X2V) return Widget2x2V.class;
        return Widget4x2.class;
    }
    public static int layoutFor(int type) {
        if (type == T_4X1) return R.layout.widget_4x1;
        if (type == T_2X2) return R.layout.widget_2x2;
        if (type == T_2X2V) return R.layout.widget_2x2v;
        return R.layout.widget_4x2;
    }
    private static int shortRes(String k) {
        return Profiles.shortRes(k);
    }
    private static int flags() { return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE; }
    private static PendingIntent switchPi(Context ctx, int type, String key, int idx) {
        Intent i = new Intent(ctx, providerClass(type));
        i.setAction(BaseWidgetProvider.ACTION_SWITCH);
        i.putExtra(BaseWidgetProvider.EXTRA_PROFILE, key);
        return PendingIntent.getBroadcast(ctx, type * 100 + idx, i, flags());
    }
    private static PendingIntent timerPi(Context ctx, int type, int minutes) {
        Intent i = new Intent(ctx, providerClass(type));
        i.setAction(BaseWidgetProvider.ACTION_TIMER);
        i.putExtra(BaseWidgetProvider.EXTRA_MINUTES, minutes);
        return PendingIntent.getBroadcast(ctx, type * 100 + 50 + minutes, i, flags());
    }
    private static PendingIntent openPi(Context ctx, int type) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(ctx, type * 100 + 90, i, flags());
    }
    private static PendingIntent customPi(Context ctx, int type) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra("open_timer", true);
        return PendingIntent.getActivity(ctx, type * 100 + 91, i, flags());
    }

    public static String readCpuCurGhz() {
        long mx = 0;
        for (int c = 0; c < 8; c++) {
            try {
                BufferedReader r = new BufferedReader(new FileReader("/sys/devices/system/cpu/cpu" + c + "/cpufreq/scaling_cur_freq"));
                String s = r.readLine();
                r.close();
                if (s != null) { long v = Long.parseLong(s.trim()); if (v > mx) mx = v; }
            } catch (Exception ignored) {}
        }
        if (mx <= 0) return "--";
        return String.format(Locale.US, "%.2f", mx / 1000000.0);
    }
    public static double[] readMem(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            double g = 1073741824.0;
            return new double[]{(mi.totalMem - mi.availMem) / g, mi.availMem / g};
        } catch (Exception e) { return new double[]{0, 0}; }
    }
    private static String countdownText(Context ctx, long deadlineMs) {
        long left = deadlineMs - System.currentTimeMillis();
        if (left <= 0) return "";
        long sec = left / 1000L;
        return ctx.getString(R.string.w_timer_fmt, String.valueOf(sec / 60), String.format(Locale.US, "%02d", sec % 60));
    }

    private static double relLum(int color) {
        double r = Color.red(color) / 255.0, g = Color.green(color) / 255.0, b = Color.blue(color) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
    private static double contrastRatio(int a, int b) {
        double l1 = relLum(a), l2 = relLum(b);
        if (l1 < l2) { double t = l1; l1 = l2; l2 = t; }
        return (l1 + 0.05) / (l2 + 0.05);
    }
    private static int ensureContrast(int color, int bg, double minRatio) {
        int c = color;
        for (int i = 0; i < 30 && contrastRatio(c, bg) < minRatio; i++) {
            float[] hsv = new float[3];
            Color.colorToHSV(c, hsv);
            if (relLum(bg) < 0.5) { hsv[2] = Math.min(1f, hsv[2] + 0.05f); hsv[1] = Math.max(0.20f, hsv[1] - 0.03f); }
            else { hsv[2] = Math.max(0.08f, hsv[2] - 0.05f); hsv[1] = Math.min(1f, hsv[1] + 0.02f); }
            c = Color.HSVToColor(hsv);
        }
        if (contrastRatio(c, bg) < 3.0) return relLum(bg) < 0.5 ? 0xFFFFFFFF : 0xFF000000;
        return c;
    }
    private static int blend(int fg, int bg, float a) {
        if (a < 0) a = 0; if (a > 1) a = 1;
        return Color.rgb(
                Math.round(Color.red(fg) * a + Color.red(bg) * (1 - a)),
                Math.round(Color.green(fg) * a + Color.green(bg) * (1 - a)),
                Math.round(Color.blue(fg) * a + Color.blue(bg) * (1 - a)));
    }

    private static Bitmap cardBitmap(Context ctx, boolean dark, float alpha, int wDp, int hDp, int style, boolean glass, int strength) {
        if (wDp <= 0) wDp = style == T_4X1 ? 304 : (style == T_4X2 ? 300 : 144);
        if (hDp <= 0) hDp = style == T_4X1 ? 76 : 168;
        float density = ctx.getResources().getDisplayMetrics().density;
        float pw = wDp * density, ph = hDp * density;
        float k = Math.min(1f, Math.min(600f / pw, 700f / ph));
        int bw = Math.max(8, Math.round(pw * k)), bh = Math.max(8, Math.round(ph * k));
        int ai = Math.max(0, Math.min(255, Math.round(255 * alpha)));
        boolean glassy = glass && strength > 0;
        String key = (dark ? "d" : "l") + "_" + ai + "_" + bw + "x" + bh + (glassy ? "_g" + strength : "");
        Bitmap cached = sCardCache.get(key);
        if (cached != null) return cached;
        Bitmap bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float radius = 16f * density * k;
        float stroke = Math.max(1f, 1f * density * k);
        int base = dark ? 0x1C1D21 : 0xFFFFFF;
        int bc = dark ? 0x34373E : 0xE3E6EA;
        RectF r = new RectF(stroke / 2f, stroke / 2f, bw - stroke / 2f, bh - stroke / 2f);
        if (glassy) {
            float st = strength / 100f;
            float mix = 0.25f + 0.55f * st;
            float veil = 0.06f + 0.16f * st;
            int baseA = Math.round(ai * (1 - mix));
            int wpA = Math.round(ai * mix);
            int veilA = Math.round(ai * veil);
            p.setColor(Color.argb(baseA, Color.red(base), Color.green(base), Color.blue(base)));
            c.drawRoundRect(r, radius, radius, p);
            Bitmap wp = ThemeUtil.wallpaperSmall(ctx);
            float ga = st * (ai / 255f);
            if (wp != null) {
                c.save();
                Path path = new Path();
                path.addRoundRect(r, radius, radius, Path.Direction.CW);
                c.clipPath(path);
                Paint pp = new Paint(Paint.FILTER_BITMAP_FLAG);
                pp.setAlpha(wpA);
                c.drawBitmap(wp, new Rect(0, 0, wp.getWidth(), wp.getHeight()), new Rect(0, 0, bw, bh), pp);
                p.setColor(Color.argb(veilA, 255, 255, 255));
                c.drawRect(0, 0, bw, bh, p);
                p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                        new int[]{Color.argb(ga(0.26f * ga), 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(ga(0.13f * ga), 0, 0, 0)},
                        new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, bw, bh, p);
                p.setShader(null);
                p.setColor(Color.argb(ga(0.18f * ga), 255, 255, 255));
                c.drawOval(new RectF(r.left + r.width() * 0.05f, r.top + r.height() * 0.03f, r.left + r.width() * 0.52f, r.top + r.height() * 0.42f), p);
                c.restore();
            }
            float rimW = Math.max(1f, 1.1f * density * k);
            RectF r2 = new RectF(r);
            r2.inset(rimW / 2f, rimW / 2f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rimW);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{Color.argb(ga(0.55f * ga), 255, 255, 255), Color.argb(ga(0.05f * ga), 255, 255, 255), Color.argb(ga(0.30f * ga), 255, 255, 255)},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(r2, Math.max(0f, radius - rimW / 2f), Math.max(0f, radius - rimW / 2f), p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setColor(Color.argb(Math.max(ai, 120), Color.red(bc), Color.green(bc), Color.blue(bc)));
            c.drawRoundRect(r, radius, radius, p);
        } else {
            p.setColor(Color.argb(ai, Color.red(base), Color.green(base), Color.blue(base)));
            c.drawRoundRect(r, radius, radius, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setColor(Color.argb(Math.max(ai, 120), Color.red(bc), Color.green(bc), Color.blue(bc)));
            c.drawRoundRect(r, radius, radius, p);
        }
        sCardCache.put(key, bm);
        return bm;
    }

    private static Bitmap shapeBitmap(Context ctx, int kind, boolean sel, boolean dark, float alpha, int wPx, int hPx) {
        if (wPx < 4) wPx = 4;
        if (hPx < 4) hPx = 4;
        int ai = Math.max(0, Math.min(255, Math.round(255 * alpha)));
        String key = kind + (sel ? "s" : "n") + (dark ? "d" : "l") + "_" + ai + "_" + wPx + "x" + hPx;
        Bitmap cached = sShapeCache.get(key);
        if (cached != null) return cached;
        Bitmap bm = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float dens = ctx.getResources().getDisplayMetrics().density;
        float radius;
        if (kind == 1 || kind == 3) radius = hPx / 2f;
        else radius = Math.min(8f * dens, Math.min(wPx, hPx) / 2f);
        int fill, stroke;
        int fillA = ai, strokeA = ai;
        boolean accentStroke = false;
        if (kind == 1) { fill = dark ? 0x1E2A3D : 0xE8F2FF; stroke = dark ? 0x4C9AFF : 0x0D84FF; accentStroke = true; fillA = Math.min(255, ai + 40); strokeA = Math.max(ai, 170); }
        else if (kind == 4) { fill = dark ? 0x2A2350 : 0xF0EBFF; stroke = dark ? 0xB39DFF : 0x7C4DFF; accentStroke = true; fillA = Math.min(255, ai + 55); strokeA = Math.max(ai, 190); }
        else if (kind == 2 || kind == 3) { fill = dark ? 0x26282D : 0xF2F3F5; stroke = dark ? 0x34373E : 0xE3E6EA; fillA = Math.min(255, ai + 20); strokeA = Math.max(ai, 110); }
        else if (sel) { fill = dark ? 0x2A2350 : 0xF0EBFF; stroke = dark ? 0xB39DFF : 0x7C4DFF; accentStroke = true; fillA = Math.min(255, ai + 45); strokeA = Math.max(ai, 170); }
        else { fill = dark ? 0x26282D : 0xF2F3F5; stroke = dark ? 0x34373E : 0xE3E6EA; fillA = Math.min(255, ai + 25); strokeA = Math.max(ai, 110); }
        p.setColor(Color.argb(fillA, Color.red(fill), Color.green(fill), Color.blue(fill)));
        RectF r = new RectF(0.75f, 0.75f, wPx - 0.75f, hPx - 0.75f);
        c.drawRoundRect(r, radius, radius, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, dens * (accentStroke ? 1.5f : 1f)));
        p.setColor(Color.argb(strokeA, Color.red(stroke), Color.green(stroke), Color.blue(stroke)));
        c.drawRoundRect(r, radius, radius, p);
        sShapeCache.put(key, bm);
        return bm;
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static void sp(RemoteViews rv, int id, float base, float s) {
        try { rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, Math.max(7f, base * s)); } catch (Exception ignored) {}
    }
    private static void pad(RemoteViews rv, int id, int h, int v) {
        try { rv.setViewPadding(id, h, v, h, v); } catch (Exception ignored) {}
    }

    public static int styleFor(int type, int wDp, int hDp) {
        if (wDp <= 0 || hDp <= 0) return type;
        int cols = Math.max(1, Math.round(wDp / 72f));
        int rows = Math.max(1, Math.round(hDp / 82f));
        if (rows <= 1) return T_4X1;
        if (cols >= 4 || (cols == 3 && rows >= 3)) return T_4X2;
        if (cols == 3) return T_2X2;
        if (cols == 2) {
            if (rows == 2) {
                if (hDp > wDp * 1.25f) return T_2X2V;
                if (type == T_2X2V && hDp >= wDp * 1.02f) return T_2X2V;
                return T_2X2;
            }
            return T_2X2V;
        }
        if (cols == 1) return T_2X2V;
        return type;
    }

    private static float scaleFor(int style, int wDp, int hDp) {
        if (wDp <= 0 || hDp <= 0) return 1f;
        float bw = style == T_4X1 ? 300f : (style == T_4X2 ? 300f : 144f);
        float bh = style == T_4X1 ? 76f : 168f;
        double g = Math.sqrt((wDp / bw) * (hDp / bh));
        float hi = style == T_4X1 ? 1.60f : 1.80f;
        return clamp((float) g, 0.62f, hi);
    }

    public static void render(Context ctx, int providerType, int style, RemoteViews rv, String profile, long deadlineMs, int wDp, int hDp) {
        if (!Profiles.valid(profile)) profile = Profiles.B;
        ctx = Lang.wrap(ctx);
        boolean dark = ThemeUtil.isDark(ctx);
        int accent = dark ? D_ACCENT : L_ACCENT;
        if (Prefs.dyn(ctx)) {
            int da = Prefs.dynAccent(ctx);
            if (da != 0) accent = da;
        }
        int cardBase = dark ? 0x1C1D21 : 0xFFFFFF;
        float wa = Prefs.effectiveWidgetAlpha(ctx);
        int effBg = cardBase;
        if (wa < 0.999f) {
            int[] pal = ThemeUtil.wallpaperPalette(ctx);
            int wp = pal[0] != 0 ? pal[0] : 0x808080;
            effBg = blend(cardBase, wp, wa);
            if (wa < 0.55f && pal[0] != 0) accent = pal[0];
        }
        accent = ensureContrast(accent, effBg, 4.5);
        int accent2 = ensureContrast(dark ? D_ACCENT2 : L_ACCENT2, effBg, 4.5);
        int text = accent;

        boolean scaled = wDp > 0 && hDp > 0;
        float s = scaleFor(style, wDp, hDp);
        int cardW = wDp > 0 ? wDp : (style == T_4X1 ? 304 : (style == T_4X2 ? 300 : 144));
        float dens = ctx.getResources().getDisplayMetrics().density;
        int lr = Math.round(20 * s);
        int tb = Math.round((style == T_4X1 ? 15 : (style == T_2X2V ? 17 : 20)) * s);
        int cw = Math.max(40, cardW - 2 * lr);
        if (scaled) { try { rv.setViewPadding(R.id.content, lr, tb, lr, tb); } catch (Exception ignored) {} }

        rv.setImageViewBitmap(R.id.bgImage, cardBitmap(ctx, dark, wa, wDp, hDp, style, Prefs.glassOn(ctx), LIQUID_STRENGTH_PCT));

        if (style == T_2X2 || style == T_2X2V) {
            rv.setTextViewText(R.id.tvTitle, ctx.getString(R.string.app_name));
            rv.setTextViewText(R.id.tvSub, ctx.getString(R.string.w_cur_fmt, ctx.getString(shortRes(profile))));
            rv.setTextColor(R.id.tvSub, accent2);
            if (scaled) { sp(rv, R.id.tvTitle, 11, s); sp(rv, R.id.tvSub, 10, s); }
        } else {
            rv.setTextViewText(R.id.tvTitle, ctx.getString(R.string.w_title_fmt, ctx.getString(shortRes(profile))));
            if (scaled) sp(rv, R.id.tvTitle, style == T_4X1 ? 10 : 12, s);
        }
        rv.setTextColor(R.id.tvTitle, text);

        int pillW = Math.max(8, Math.round(54 * s * dens)), pillH = Math.max(6, Math.round(18 * s * dens));
        rv.setImageViewBitmap(R.id.bgOpen, shapeBitmap(ctx, 1, true, dark, wa, pillW, pillH));
        rv.setTextViewText(R.id.btnOpen, ctx.getString(R.string.w_in_app));
        rv.setTextColor(R.id.btnOpen, text);
        rv.setOnClickPendingIntent(R.id.openBox, openPi(ctx, providerType));
        if (scaled) sp(rv, R.id.btnOpen, style == T_4X1 ? 9 : (style == T_4X2 ? 10 : 9), s);

        int[] labels = style == T_2X2V ? new int[]{R.string.w_af, R.string.w_bf, R.string.w_cf, R.string.w_df}
                : new int[]{R.string.w_a, R.string.w_b, R.string.w_c, R.string.w_d};
        int baseBtn = style == T_4X1 ? 10 : (style == T_4X2 ? 12 : 11);
        int pvBase = style == T_4X1 ? 1 : (style == T_4X2 ? 6 : (style == T_2X2 ? 8 : 5));
        int btnHdp;
        int btnWdp;
        if (style == T_4X1) { btnWdp = Math.round((cw - 9 * s) / 4f); btnHdp = Math.round(16 * s); }
        else if (style == T_4X2) { btnWdp = Math.round((cw - 12 * s) / 4f); btnHdp = Math.round(26 * s); }
        else if (style == T_2X2) { btnWdp = Math.round((cw - 4 * s) / 2f); btnHdp = Math.round(32 * s); }
        else { btnWdp = cw; btnHdp = Math.round(27 * s); }
        int btnWpx = Math.max(8, Math.round(btnWdp * dens)), btnHpx = Math.max(6, Math.round(btnHdp * dens));
        for (int i = 0; i < 4; i++) {
            String k = Profiles.KEYS[i];
            boolean sel = k.equals(profile);
            rv.setImageViewBitmap(BTN_BG[i], shapeBitmap(ctx, sel ? 4 : 0, sel, dark, wa, btnWpx, btnHpx));
            rv.setTextColor(BTN_LBL[i], sel ? accent2 : text);
            rv.setTextViewText(BTN_LBL[i], ctx.getString(labels[i]));
            rv.setOnClickPendingIntent(BTN_BOX[i], switchPi(ctx, providerType, k, i));
            if (scaled) {
                sp(rv, BTN_LBL[i], baseBtn, s);
                pad(rv, BTN_LBL[i], 0, Math.max(1, Math.round(pvBase * s)));
            }
        }

        if (style == T_4X1 || style == T_4X2) {
            String max = Shell.readCapGhz();
            String cur = readCpuCurGhz();
            double[] mem = readMem(ctx);
            String curTxt = "--".equals(cur) ? "--" : cur + "G";
            String capTxt = max + "G";
            String used = String.format(Locale.US, "%.1f", mem[0]) + "G";
            String total = String.format(Locale.US, "%.1f", mem[0] + mem[1]) + "G";
            int load = readLoadPct();
            int temp = readTempC();
            String env = ctx.getString(R.string.w_env_fmt, load, temp);
            if (style == T_4X1) {
                int wpx = Math.max(8, Math.round(cw * dens)), hpx = Math.max(6, Math.round(15 * s * dens));
                rv.setImageViewBitmap(R.id.bgInfo, shapeBitmap(ctx, 2, false, dark, wa, wpx, hpx));
                rv.setTextViewText(R.id.tvCpu, ctx.getString(R.string.w_cpu_fmt, curTxt, capTxt));
                rv.setTextViewText(R.id.tvMem, ctx.getString(R.string.w_mem_fmt, used, total));
                rv.setTextViewText(R.id.tvEnv, env);
                rv.setTextColor(R.id.tvCpu, text);
                rv.setTextColor(R.id.tvMem, text);
                rv.setTextColor(R.id.tvEnv, text);
                if (scaled) { sp(rv, R.id.tvCpu, 8, s); sp(rv, R.id.tvMem, 8, s); sp(rv, R.id.tvEnv, 8, s); }
            } else {
                int twpx = Math.max(8, Math.round(((cw - 5 * s) / 2f) * dens)), thpx = Math.max(6, Math.round(34 * s * dens));
                rv.setImageViewBitmap(R.id.bgCpu, shapeBitmap(ctx, 2, false, dark, wa, twpx, thpx));
                rv.setImageViewBitmap(R.id.bgMem, shapeBitmap(ctx, 2, false, dark, wa, twpx, thpx));
                rv.setTextViewText(R.id.tvCpuLab, ctx.getString(R.string.w_label_cpu));
                rv.setTextViewText(R.id.tvMemLab, ctx.getString(R.string.w_label_mem));
                rv.setTextColor(R.id.tvCpuLab, text);
                rv.setTextColor(R.id.tvMemLab, text);
                rv.setTextViewText(R.id.tvCpu, ctx.getString(R.string.w_cpu_fmt2, curTxt, capTxt));
                rv.setTextViewText(R.id.tvMem, ctx.getString(R.string.w_mem_fmt2, used, total));
                rv.setTextColor(R.id.tvCpu, text);
                rv.setTextColor(R.id.tvMem, text);
                rv.setTextViewText(R.id.tvEnv, env);
                rv.setTextColor(R.id.tvEnv, text);
                if (scaled) {
                    sp(rv, R.id.tvCpuLab, 9, s); sp(rv, R.id.tvMemLab, 9, s);
                    sp(rv, R.id.tvCpu, 11, s); sp(rv, R.id.tvMem, 11, s);
                    sp(rv, R.id.tvEnv, 10, s);
                }
            }
        }
        if (style == T_4X2) {
            int chipWpx = Math.max(6, Math.round(36 * s * dens)), chipHpx = Math.max(4, Math.round(17 * s * dens));
            int[] names = {R.string.w_t15, R.string.w_t30, R.string.w_t60, R.string.w_tcustom};
            for (int i = 0; i < 4; i++) {
                rv.setImageViewBitmap(CHIP_BG[i], shapeBitmap(ctx, 3, false, dark, wa, chipWpx, chipHpx));
                rv.setTextViewText(CHIP_LBL[i], ctx.getString(names[i]));
                rv.setTextColor(CHIP_LBL[i], text);
                if (scaled) sp(rv, CHIP_LBL[i], 10, s);
            }
            rv.setOnClickPendingIntent(CHIP_BOX[0], timerPi(ctx, providerType, 15));
            rv.setOnClickPendingIntent(CHIP_BOX[1], timerPi(ctx, providerType, 30));
            rv.setOnClickPendingIntent(CHIP_BOX[2], timerPi(ctx, providerType, 60));
            rv.setOnClickPendingIntent(CHIP_BOX[3], customPi(ctx, providerType));
            rv.setTextViewText(R.id.tvCountdown, countdownText(ctx, deadlineMs));
            rv.setTextColor(R.id.tvCountdown, text);
            if (scaled) sp(rv, R.id.tvCountdown, 10, s);
        }
    }

    private static long sPrevTotal = 0, sPrevIdle = 0;

    public static int readLoadPct() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/stat"));
            String line = r.readLine();
            r.close();
            if (line != null) {
                String[] p = line.trim().split("\\s+");
                if (p.length >= 8) {
                    long total = 0, idle = 0;
                    for (int i = 1; i < p.length && i <= 8; i++) {
                        long v = Long.parseLong(p[i]);
                        total += v;
                        if (i == 4 || i == 5) idle += v;
                    }
                    long dt = total - sPrevTotal, di = idle - sPrevIdle;
                    sPrevTotal = total; sPrevIdle = idle;
                    if (dt > 0) {
                        int pct = (int) ((dt - di) * 100 / dt);
                        if (pct < 0) pct = 0;
                        if (pct > 100) pct = 100;
                        return pct;
                    }
                }
            }
        } catch (Exception ignored) {}
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/loadavg"));
            String s = r.readLine();
            r.close();
            if (s != null) {
                float l = Float.parseFloat(s.trim().split("\\s+")[0]);
                int cores = Runtime.getRuntime().availableProcessors();
                int pct = Math.round(l * 100f / Math.max(1, cores));
                return Math.max(0, Math.min(100, pct));
            }
        } catch (Exception ignored) {}
        return 0;
    }

    public static int readTempC() {
        int best = -1;
        try {
            File dir = new File("/sys/class/thermal");
            File[] zones = dir.listFiles();
            if (zones != null) {
                for (File z : zones) {
                    if (!z.getName().startsWith("thermal_zone")) continue;
                    try {
                        BufferedReader r = new BufferedReader(new FileReader(new File(z, "temp")));
                        String s = r.readLine();
                        r.close();
                        if (s == null) continue;
                        long v = Long.parseLong(s.trim());
                        int c;
                        if (v >= 10000) c = (int) (v / 1000);
                        else if (v >= 1000) c = (int) (v / 100);
                        else if (v > 100) c = (int) (v / 10);
                        else c = (int) v;
                        if (c > 0 && c <= 120 && c > best) best = c;
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        return best < 0 ? 0 : best;
    }

    private static int[] sizeOf(AppWidgetManager awm, int id) {
        try {
            Bundle o = awm.getAppWidgetOptions(id);
            return new int[]{o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)};
        } catch (Exception e) { return new int[]{0, 0}; }
    }

    public static RemoteViews build(Context ctx, int type) { return buildFor(ctx, type, -1); }

    public static RemoteViews buildFor(Context ctx, int type, int widgetId) {
        int w = 0, h = 0;
        if (widgetId >= 0) {
            int[] sz = sizeOf(AppWidgetManager.getInstance(ctx), widgetId);
            w = sz[0]; h = sz[1];
        }
        int style = styleFor(type, w, h);
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), layoutFor(style));
        String profile = Shell.readState();
        if (profile.isEmpty()) profile = Prefs.profile(ctx);
        long deadlineMs = Shell.readDeadlineSec() * 1000L;
        render(ctx, type, style, rv, profile, deadlineMs, w, h);
        return rv;
    }

    public static void refreshAll(Context ctx) {
        AppWidgetManager awm = AppWidgetManager.getInstance(ctx);
        String profile = Shell.readState();
        if (profile.isEmpty()) profile = Prefs.profile(ctx);
        long deadlineMs = Shell.readDeadlineSec() * 1000L;
        for (int type = 1; type <= 4; type++) {
            ComponentName cn = new ComponentName(ctx, providerClass(type));
            int[] ids = awm.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) continue;
            for (int id : ids) {
                int[] sz = sizeOf(awm, id);
                int style = styleFor(type, sz[0], sz[1]);
                RemoteViews rv = new RemoteViews(ctx.getPackageName(), layoutFor(style));
                render(ctx, type, style, rv, profile, deadlineMs, sz[0], sz[1]);
                awm.updateAppWidget(id, rv);
            }
        }
    }

    public static void refreshLive(Context ctx) { refreshAll(ctx); }
}
