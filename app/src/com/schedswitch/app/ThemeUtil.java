package com.schedswitch.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.TextView;

import java.io.File;
import java.util.List;

public final class ThemeUtil {
    public static Context wrap(Context base) {
        Context c = Lang.wrap(base);
        String t = Prefs.theme(c);
        if (!"system".equals(t)) {
            Configuration cfg = new Configuration(c.getResources().getConfiguration());
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | ("dark".equals(t) ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
            c = c.createConfigurationContext(cfg);
        }
        return c;
    }

    public static void excludeFromRecents(Activity a, boolean b) {
        try {
            ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                List<ActivityManager.AppTask> ts = am.getAppTasks();
                if (ts != null) for (ActivityManager.AppTask t : ts) t.setExcludeFromRecents(b);
            }
        } catch (Exception ignored) {}
    }

    public static boolean isDark(Context c) {
        if ("dark".equals(Prefs.theme(c))) return true;
        if ("light".equals(Prefs.theme(c))) return false;
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int accent(Context c) {
        if (Prefs.dyn(c)) {
            int a = Prefs.dynAccent(c);
            if (a != 0) return a;
        }
        return c.getColor(R.color.accent);
    }

    private static boolean sBgActive = false;
    private static boolean sBgDark = true;
    private static int sBgPrimary = 0;
    private static int sBgSecondary = 0;
    private static int sPageEff = 0;
    private static Bitmap sBgBitmap = null;
    private static int sBgScrim = 0x66000000;

    public static void apply(Activity a) {
        applyBackground(a);
        applyAccent(a, adaptiveAccent(a));
        applyBgText(a);
        applyReadability(a);
    }

    public static int adaptiveAccent(Context c) {
        int acc = accent(c);
        if (sBgActive) acc = contrastAccent(acc, sBgDark);
        return acc;
    }

    public static void applyBackground(Activity a) {
        sBgActive = false;
        sPageEff = a.getColor(R.color.bg_page);
        sBgBitmap = null;
        sBgScrim = 0x66000000;
        String path = Prefs.bgPath(a);
        if (path == null || path.isEmpty()) return;
        File f = new File(path);
        if (!f.exists()) return;
        try {
            int sw = a.getResources().getDisplayMetrics().widthPixels;
            int sh = a.getResources().getDisplayMetrics().heightPixels;
            Bitmap src = decode(f.getAbsolutePath(), Math.max(sw, sh));
            if (src == null) return;
            String mode = Prefs.bgMode(a);
            Bitmap bg;
            if ("stretch".equals(mode)) {
                bg = Bitmap.createScaledBitmap(src, sw, sh, true);
            } else if ("center".equals(mode)) {
                float scale = Math.min((float) sw / src.getWidth(), (float) sh / src.getHeight());
                int nw = Math.max(1, Math.round(src.getWidth() * scale));
                int nh = Math.max(1, Math.round(src.getHeight() * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(src, nw, nh, true);
                bg = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bg);
                c.drawColor(isDark(a) ? 0xFF121316 : 0xFFF7F8FA);
                c.drawBitmap(scaled, (sw - nw) / 2f, (sh - nh) / 2f, null);
            } else {
                float scale = Math.max((float) sw / src.getWidth(), (float) sh / src.getHeight());
                int nw = Math.round(src.getWidth() * scale), nh = Math.round(src.getHeight() * scale);
                Bitmap scaled = Bitmap.createScaledBitmap(src, nw, nh, true);
                int x = Math.max(0, (nw - sw) / 2), y = Math.max(0, (nh - sh) / 2);
                bg = Bitmap.createBitmap(scaled, x, y, sw, sh);
            }
            double lum = luminance(bg);
            sBgActive = true;
            sBgDark = lum < 0.5;
            int avg = average(bg);
            sBgScrim = sBgDark ? 0x66000000 : 0x66FFFFFF;
            sPageEff = sBgDark ? blendColor(0xFF000000, avg, 0.40f) : blendColor(0xFFFFFFFF, avg, 0.40f);
            sBgBitmap = bg;
            sBgPrimary = sBgDark ? 0xFFF2F4F8 : 0xFF1A1A1A;
            sBgSecondary = sBgDark ? 0xFFD0D5DD : 0xFF374151;
            Drawable img = new BitmapDrawable(a.getResources(), bg);
            Drawable scrim = new ColorDrawable(sBgDark ? 0x66000000 : 0x66FFFFFF);
            LayerDrawable ld = new LayerDrawable(new Drawable[]{img, scrim});
            ld.setLayerGravity(0, Gravity.FILL);
            Window w = a.getWindow();
            if (w != null) w.setBackgroundDrawable(ld);
            View content = a.findViewById(android.R.id.content);
            if (content != null) content.setBackgroundColor(Color.TRANSPARENT);
            if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
                ((ViewGroup) content).getChildAt(0).setBackgroundColor(Color.TRANSPARENT);
            }
        } catch (Exception ignored) { sBgActive = false; }
    }

    private static double luminance(Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight();
        double sum = 0; int n = 0;
        int sy = Math.max(1, h / 32), sx = Math.max(1, w / 32);
        for (int y = 0; y < h; y += sy) {
            for (int x = 0; x < w; x += sx) {
                int p = bm.getPixel(x, y);
                sum += (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)) / 255.0;
                n++;
            }
        }
        return n == 0 ? 0.5 : sum / n;
    }

    public static int contrastAccent(int accent, boolean darkBg) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        if (darkBg) {
            hsv[1] = Math.min(hsv[1], 0.72f);
            hsv[2] = Math.max(hsv[2], 0.92f);
        } else {
            hsv[1] = Math.max(hsv[1], 0.65f);
            hsv[2] = Math.min(hsv[2], 0.52f);
        }
        return Color.HSVToColor(hsv);
    }

    public static void applyBgText(Activity a) {
        if (!sBgActive) return;
        int acc = adaptiveAccent(a);
        View root = a.findViewById(android.R.id.content);
        bgText(root, acc, a.getColor(R.color.text_primary), a.getColor(R.color.text_secondary), a.getColor(R.color.accent));
    }

    private static void bgText(View v, int acc, int defP, int defS, int defA) {
        if (v == null) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (!insideCard(t)) {
                int c = t.getCurrentTextColor();
                if (c == defP) t.setTextColor(sBgPrimary);
                else if (c == defS) t.setTextColor(sBgSecondary);
                else if (c == defA) t.setTextColor(acc);
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) bgText(g.getChildAt(i), acc, defP, defS, defA);
        }
    }

    private static boolean insideCard(View v) {
        ViewParent p = v.getParent();
        while (p instanceof View) {
            View pv = (View) p;
            if (pv.getId() == android.R.id.content) break;
            Drawable d = pv.getBackground();
            if (d instanceof GradientDrawable || sOverlay.containsKey(pv)) return true;
            p = pv.getParent();
        }
        return false;
    }

    public static void applyAccent(Activity a, int accent) {
        int def = a.getColor(R.color.accent);
        if (accent == def) return;
        View root = a.findViewById(android.R.id.content);
        tint(root, accent, def);
    }

    private static void tint(View v, int accent, int def) {
        if (v == null) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getCurrentTextColor() == def) t.setTextColor(accent);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tint(g.getChildAt(i), accent, def);
        }
    }

    public static void applyAlpha(Activity a) {
        View root = a.findViewById(android.R.id.content);
        applyAlphaToView(root, Prefs.effectiveAlpha(a));
        applyReadability(a);
    }

    private static final java.util.WeakHashMap<View, Integer> sOrigColor = new java.util.WeakHashMap<>();

    private static int blendColor(int fg, int bg, float a) {
        if (a < 0) a = 0; if (a > 1) a = 1;
        return Color.rgb(
                Math.round(Color.red(fg) * a + Color.red(bg) * (1 - a)),
                Math.round(Color.green(fg) * a + Color.green(bg) * (1 - a)),
                Math.round(Color.blue(fg) * a + Color.blue(bg) * (1 - a)));
    }

    public static float boostedAlpha(Context c) {
        float a = Prefs.effectiveAlpha(c);
        return a <= 0.70f ? Math.min(1f, a + 0.15f) : a;
    }

    /** 液态玻璃固定强度（与透明度滑块解耦） */
    public static final float LIQUID_STRENGTH = 0.75f;

    /** 读取 GradientDrawable 的真实圆角（部分 ROM 上 getCornerRadius/getOutline 返回 0，需读内部状态）。 */
    private static float[] gdRadii(GradientDrawable gd) {
        try {
            java.lang.reflect.Field sf = GradientDrawable.class.getDeclaredField("mGradientState");
            sf.setAccessible(true);
            Object st = sf.get(gd);
            if (st == null) return null;
            Class<?> sc = st.getClass();
            try {
                java.lang.reflect.Field af = sc.getDeclaredField("mRadiusArray");
                af.setAccessible(true);
                float[] arr = (float[]) af.get(st);
                if (arr != null && arr.length >= 8) return arr;
            } catch (Throwable ignored) {}
            try {
                java.lang.reflect.Field rf = sc.getDeclaredField("mRadius");
                rf.setAccessible(true);
                float r = rf.getFloat(st);
                if (r > 0f) return new float[]{r};
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        return null;
    }

    private static final java.util.WeakHashMap<View, GradientDrawable> sOrigBg = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<View, LiquidOverlay> sOverlay = new java.util.WeakHashMap<>();

    private static int ga(float a) { return Math.max(0, Math.min(255, Math.round(a * 255f))); }

    private static GradientDrawable baseDrawable(View v) {
        Drawable d = v.getBackground();
        if (d instanceof LayerDrawable && sOverlay.containsKey(v)) {
            GradientDrawable cur = sOrigBg.get(v);
            if (cur != null) return cur;
        }
        if (d instanceof GradientDrawable) {
            GradientDrawable gd = (GradientDrawable) d.mutate();
            GradientDrawable prev = sOrigBg.get(v);
            if (prev != gd) {
                sOverlay.remove(v);
                sOrigColor.remove(v);
                sBaseText.remove(v);
                sAppliedText.remove(v);
                sBaseHint.remove(v);
                sAppliedHint.remove(v);
                sOrigBg.put(v, gd);
            }
            return gd;
        }
        sOverlay.remove(v);
        return null;
    }

    private static LiquidOverlay overlayFor(View v, GradientDrawable gd) {
        LiquidOverlay ov = sOverlay.get(v);
        if (ov == null) {
            float[] radii = null;
            float radius = 0f;
            try { radii = gd.getCornerRadii(); radius = gd.getCornerRadius(); } catch (Exception ignored) {}
            if ((radii == null || radii.length < 8) && radius <= 0f) {
                float[] r2 = gdRadii(gd);
                if (r2 != null) {
                    if (r2.length >= 8) radii = r2;
                    else if (r2[0] > 0f) radius = r2[0];
                }
            }
            ov = new LiquidOverlay(v.getContext().getResources().getDisplayMetrics().density, radii, radius);
            sOverlay.put(v, ov);
            v.setBackground(new LayerDrawable(new Drawable[]{gd, ov}));
        }
        return ov;
    }

    private static void clearOverlay(View v, GradientDrawable gd) {
        if (sOverlay.remove(v) != null) v.setBackground(gd);
    }

    /**
     * 液态玻璃高光/折射叠加层：在原有圆角填充之上绘制顶部柔光、左上镜面高光、
     * 边缘渐变折射亮边与底部内阴影。真实折射可用时由系统着色器接管，这里保持模拟。
     */
    static final class LiquidOverlay extends Drawable {
        private final float density;
        private final float[] radii;
        private final float radius;
        private float glassAlpha = 0f;
        private boolean dark = true;
        private int bodyColor = 0;
        private float bodyAlpha = 0f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        LiquidOverlay(float density, float[] radii, float radius) {
            this.density = density;
            this.radii = radii;
            this.radius = radius;
        }

        void update(float glassAlpha, boolean dark, int wpColor) {
            update(glassAlpha, dark, wpColor, 0, 0f);
        }

        void update(float glassAlpha, boolean dark, int wpColor, int bodyColor, float bodyAlpha) {
            this.glassAlpha = Math.max(0f, Math.min(1f, glassAlpha));
            this.dark = dark;
            this.bodyColor = bodyColor;
            this.bodyAlpha = Math.max(0f, Math.min(1f, bodyAlpha));
            invalidateSelf();
        }

        private Path pathFor(RectF r, float inset) {
            RectF rr = new RectF(r);
            rr.inset(inset, inset);
            Path path = new Path();
            if (radii != null && radii.length >= 8) {
                float[] a = new float[8];
                for (int i = 0; i < 8; i++) a[i] = Math.max(0f, radii[i] - inset);
                path.addRoundRect(rr, a, Path.Direction.CW);
            } else {
                float rad = Math.max(0f, radius - inset);
                path.addRoundRect(rr, rad, rad, Path.Direction.CW);
            }
            return path;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float ga = glassAlpha;
            if (ga <= 0.004f) return;
            RectF r = new RectF(b);
            Path clip = pathFor(r, 0f);
            if (bodyAlpha > 0.004f) {
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor((bodyColor & 0x00FFFFFF) | (ga(bodyAlpha) << 24));
                c.drawPath(clip, p);
            }
            c.save();
            c.clipPath(clip);
            float w = r.width(), h = r.height();
            float g = dark ? 0.85f : 1f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{Color.argb(ga(0.26f * ga * g), 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(ga(0.13f * ga), 0, 0, 0)},
                    new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(r, p);
            p.setShader(null);
            p.setColor(Color.argb(ga(0.18f * ga * g), 255, 255, 255));
            c.drawOval(new RectF(r.left + w * 0.05f, r.top + h * 0.03f, r.left + w * 0.52f, r.top + h * 0.40f), p);
            c.restore();

            float rim = Math.max(1f, 1.1f * density);
            Path rimPath = pathFor(r, rim * 0.5f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rim);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{Color.argb(ga(0.55f * ga * g), 255, 255, 255), Color.argb(ga(0.05f * ga), 255, 255, 255), Color.argb(ga(0.30f * ga), 255, 255, 255)},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(rimPath, p);
            p.setShader(null);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static void applyInputGlass(View v, float use) {
        try {
            GradientDrawable g = baseDrawable(v);
            if (g == null) return;
            Context ctx = v.getContext();
            Integer orig = sOrigColor.get(v);
            if (orig == null) {
                try { android.content.res.ColorStateList csl = g.getColor(); if (csl != null) { orig = csl.getDefaultColor(); sOrigColor.put(v, orig); } } catch (Exception ignored) {}
            }
            boolean dk = isDark(ctx);
            if (orig == null) orig = dk ? 0x26282D : 0xFFFFFF;
            int c = orig;
            boolean glass = Prefs.btnGlassOn(ctx);
            int[] pal = wallpaperPalette(ctx);
            int wp = pal[0] != 0 ? pal[0] : 0x808080;
            if (glass) {
                float st = LIQUID_STRENGTH;
                float mix = dk ? (0.16f + 0.30f * st) : (0.25f + 0.55f * st);
                float veil = dk ? (0.02f + 0.05f * st) : (0.06f + 0.16f * st);
                c = blendColor(orig, wp, mix);
                c = blendColor(0xFFFFFF, c, veil);
            }
            int a = Math.round(255 * use);
            g.setColor((c & 0x00FFFFFF) | (a << 24));
            int sc = ctx.getColor(R.color.input_stroke);
            g.setStroke(Math.max(2, Math.round(1.5f * ctx.getResources().getDisplayMetrics().density)),
                    Color.argb(Math.max(a, 180), Color.red(sc), Color.green(sc), Color.blue(sc)));
            if (glass) {
                overlayFor(v, g).update(use * LIQUID_STRENGTH, dk, wp);
            } else {
                clearOverlay(v, g);
            }
            if (v instanceof android.widget.EditText) {
                android.widget.EditText et = (android.widget.EditText) v;
                double lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
                boolean darkText = lum > 0.5;
                et.setTextColor(darkText ? 0xFF1A1A1A : 0xFFF2F4F8);
                et.setHintTextColor(darkText ? 0xFF3A3F47 : 0xFFDCE1E8);
            }
        } catch (Exception ignored) {}
    }

    public static void applyFixedGlass(View v, float alpha, float strength) {
        try {
            GradientDrawable g = baseDrawable(v);
            if (g == null) return;
            Context ctx = v.getContext();
            Integer origI = sOrigColor.get(v);
            if (origI == null) {
                origI = 0xF2F3F5;
                try { android.content.res.ColorStateList csl = g.getColor(); if (csl != null) origI = csl.getDefaultColor(); } catch (Exception ignored) {}
                sOrigColor.put(v, origI);
            }
            int orig = origI;
            boolean dk = isDark(ctx);
            int[] pal = wallpaperPalette(ctx);
            int wp = pal[0] != 0 ? pal[0] : 0x808080;
            float st = strength;
            float mix = dk ? (0.16f + 0.30f * st) : (0.25f + 0.55f * st);
            float veil = dk ? (0.02f + 0.05f * st) : (0.06f + 0.16f * st);
            int c = blendColor(orig, wp, mix);
            c = blendColor(0xFFFFFF, c, veil);
            int a = Math.round(255 * alpha);
            g.setColor((c & 0x00FFFFFF) | (a << 24));
            int bc = dk ? 0x34373E : 0xE3E6EA;
            g.setStroke(Math.max(1, Math.round(ctx.getResources().getDisplayMetrics().density)), Color.argb(Math.max(a, 70), Color.red(bc), Color.green(bc), Color.blue(bc)));
            int bodyColor = dk ? blendColor(0x1A1C22, wp, 0.45f) : blendColor(wp, 0xFFFFFF, 0.22f);
            float bodyAlpha = Math.min(0.85f, 0.72f * strength);
            overlayFor(v, g).update(Math.max(strength, 0.01f), dk, wp, bodyColor, bodyAlpha);
        } catch (Exception ignored) {}
    }

    public static void applyAlphaToView(View v, float al) {
        if (v == null) return;
        boolean special = (v instanceof android.widget.EditText) || "boost15".equals(v.getTag());
        float use = special ? boostedAlpha(v.getContext()) : al;
        if (v instanceof android.widget.EditText) {
            applyInputGlass(v, use);
            return;
        }
        try {
            GradientDrawable g = baseDrawable(v);
            if (g != null) {
                Context ctx = v.getContext();
                Integer orig = sOrigColor.get(v);
                if (orig == null) {
                    try { android.content.res.ColorStateList csl = g.getColor(); if (csl != null) { orig = csl.getDefaultColor(); sOrigColor.put(v, orig); } } catch (Exception ignored) {}
                }
                int a = Math.round(255 * use);
                boolean dk = isDark(ctx);
                if (orig != null && Prefs.btnGlassOn(ctx)) {
                    float st = LIQUID_STRENGTH;
                    int[] pal = wallpaperPalette(ctx);
                    int wp = pal[0] != 0 ? pal[0] : 0x808080;
                    float mix = dk ? (0.16f + 0.30f * st) : (0.25f + 0.55f * st);
                    float veil = dk ? (0.02f + 0.05f * st) : (0.06f + 0.16f * st);
                    int c = blendColor(orig, wp, mix);
                    c = blendColor(0xFFFFFF, c, veil);
                    g.setColor((c & 0x00FFFFFF) | (a << 24));
                    overlayFor(v, g).update(use * LIQUID_STRENGTH, dk, wp);
                } else {
                    clearOverlay(v, g);
                    if (orig != null) g.setColor((orig & 0x00FFFFFF) | (a << 24));
                    else g.setAlpha(a);
                }
            }
        } catch (Exception ignored) {}
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) applyAlphaToView(g.getChildAt(i), al);
        }
    }

    // ================= 可读性与可分辨性（深色 / 浅色 / 透明 / 液态玻璃 / 背景图） =================
    private static final double MIN_TEXT_CONTRAST = 4.5;
    private static final double MIN_HINT_CONTRAST = 3.0;
    private static final double MIN_SURFACE_CONTRAST = 1.15;
    private static final java.util.WeakHashMap<TextView, Integer> sBaseText = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<TextView, Integer> sAppliedText = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<TextView, Integer> sBaseHint = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<TextView, Integer> sAppliedHint = new java.util.WeakHashMap<>();

    public static double relLum(int c) {
        double r = Color.red(c) / 255.0, g = Color.green(c) / 255.0, b = Color.blue(c) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    public static double contrastRatio(int a, int b) {
        double l1 = relLum(a), l2 = relLum(b);
        if (l1 < l2) { double t = l1; l1 = l2; l2 = t; }
        return (l1 + 0.05) / (l2 + 0.05);
    }

    /** 保证前景色在给定背景上达到最小对比度；保留色相，逐步向白或黑混合。 */
    public static int ensureContrast(int fg, int bg, double min) {
        fg |= 0xFF000000;
        if (contrastRatio(fg, bg) >= min) return fg;
        int white = 0xFFFFFFFF, black = 0xFF000000;
        int first = relLum(bg) < 0.5 ? white : black;
        int second = first == white ? black : white;
        int r = mixToward(fg, first, bg, min);
        if (r != 0) return r;
        r = mixToward(fg, second, bg, min);
        if (r != 0) return r;
        return contrastRatio(first, bg) >= contrastRatio(second, bg) ? first : second;
    }

    private static int mixToward(int fg, int target, int bg, double min) {
        for (int i = 1; i <= 24; i++) {
            int cand = blendColor(target, fg, i / 24f);
            if (contrastRatio(cand, bg) >= min) return cand;
        }
        return 0;
    }

    /** 保证对比度落在 [min, max]：不足则提亮/压暗到达 min，过高则向背景靠拢压到 max 以内。 */
    public static int ensureContrastRange(int fg, int bg, double min, double max) {
        fg |= 0xFF000000;
        double cr = contrastRatio(fg, bg);
        if (cr < min) {
            int white = 0xFFFFFFFF, black = 0xFF000000;
            int first = relLum(bg) < 0.5 ? white : black;
            int second = first == white ? black : white;
            int r = mixToward(fg, first, bg, min);
            if (r == 0) r = mixToward(fg, second, bg, min);
            if (r != 0) fg = r;
            else fg = contrastRatio(first, bg) >= contrastRatio(second, bg) ? first : second;
            cr = contrastRatio(fg, bg);
        }
        if (cr > max) {
            for (int i = 1; i <= 30; i++) {
                int cand = blendColor(bg, fg, i / 30f);
                double c2 = contrastRatio(cand, bg);
                if (c2 <= max) {
                    if (c2 >= min) return cand;
                    break;
                }
            }
        }
        return fg;
    }

    /** 文字层级：2=标题/按钮标题（高对比），1=说明文字（可读但更柔和），0=强调色等其它。 */
    private static int textTier(int base) {
        int c = base | 0xFF000000;
        if (c == 0xFFF2F4F8 || c == 0xFFE8EAED || c == 0xFFFFFFFF
                || c == 0xFF1A1A1A || c == 0xFF000000) return 2;
        if (c == 0xFF9AA0A6 || c == 0xFFD0D5DD || c == 0xFF6B7280 || c == 0xFF374151) return 1;
        return 0;
    }

    /** 调整表面填充色，使其与父级背景合成后仍可区分（对比度 >= min）。 */
    private static int ensureSurface(int rgb, int parentEff, float alpha, double min) {
        int eff = blendColor(rgb, parentEff, alpha);
        if (contrastRatio(eff, parentEff) >= min) return rgb;
        int white = 0xFFFFFFFF, black = 0xFF000000;
        int first = relLum(parentEff) < 0.5 ? white : black;
        int second = first == white ? black : white;
        int r = mixSurfaceToward(rgb, first, parentEff, alpha, min);
        if (r != 0) return r;
        r = mixSurfaceToward(rgb, second, parentEff, alpha, min);
        if (r != 0) return r;
        return first;
    }

    private static int mixSurfaceToward(int rgb, int target, int parentEff, float alpha, double min) {
        for (int i = 1; i <= 30; i++) {
            int cand = blendColor(target, rgb, i / 30f);
            if (contrastRatio(blendColor(cand, parentEff, alpha), parentEff) >= min) return cand;
        }
        return 0;
    }

    /** 状态色：已授权/已开启为醒目的绿，未授权/未开启为醒目的红（深浅主题分别取亮/深）。 */
    public static int statusColor(Context c, boolean ok) {
        boolean dk = isDark(c);
        if (ok) return dk ? 0xFF4ADE80 : 0xFF0B8F45;
        return dk ? 0xFFFF6B6B : 0xFFD32F2F;
    }

    public static void applyReadability(Activity a) {
        if (a == null) return;
        View root = a.findViewById(android.R.id.content);
        applyReadabilityTo(root, a);
    }

    private static final java.util.WeakHashMap<View, Boolean> sRelayout = new java.util.WeakHashMap<>();

    public static void applyReadabilityTo(final View root, final Context ctx) {
        if (root == null || ctx == null) return;
        boolean dark = isDark(ctx);
        int pageEff = sPageEff != 0 ? sPageEff : ctx.getColor(R.color.bg_page);
        readabilityWalk(root, pageEff, true, dark);
        // 首次调用时视图可能尚未完成布局，布局完成后按真实位置重算一次
        if (!root.isLaidOut() && sRelayout.put(root, Boolean.TRUE) == null) {
            root.post(new Runnable() {
                @Override public void run() {
                    sRelayout.remove(root);
                    if (root.getWidth() > 0 && root.getHeight() > 0) {
                        boolean d2 = isDark(ctx);
                        int pe = sPageEff != 0 ? sPageEff : ctx.getColor(R.color.bg_page);
                        readabilityWalk(root, pe, true, d2);
                    }
                }
            });
        }
    }

    /** 采样视图所在屏幕区域的实际背景色（背景图 + 遮罩）；无背景图时返回页面底色。 */
    private static int localBackdrop(View v, int pageEff) {
        Bitmap bg = sBgBitmap;
        if (bg == null) return pageEff;
        try {
            int w = v.getWidth(), h = v.getHeight();
            if (w <= 0 || h <= 0) return pageEff;
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            int bw = bg.getWidth(), bh = bg.getHeight();
            long r = 0, g = 0, b = 0; int n = 0;
            for (int iy = 0; iy < 3; iy++) {
                for (int ix = 0; ix < 3; ix++) {
                    int x = loc[0] + (int) ((ix + 0.5f) * w / 3f);
                    int y = loc[1] + (int) ((iy + 0.5f) * h / 3f);
                    x = Math.max(0, Math.min(bw - 1, x));
                    y = Math.max(0, Math.min(bh - 1, y));
                    int p = bg.getPixel(x, y);
                    r += Color.red(p); g += Color.green(p); b += Color.blue(p); n++;
                }
            }
            if (n == 0) return pageEff;
            int avg = Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
            int scrim = sBgScrim;
            return blendColor(scrim, avg, Color.alpha(scrim) / 255f);
        } catch (Exception e) {
            return pageEff;
        }
    }

    private static GradientDrawable currentGd(View v) {
        Drawable d = v.getBackground();
        if (d instanceof LayerDrawable && sOverlay.containsKey(v)) return sOrigBg.get(v);
        if (d instanceof GradientDrawable) return (GradientDrawable) d;
        return null;
    }

    private static void readabilityWalk(View v, int parentEff, boolean parentIsPage, boolean dark) {
        if (v == null) return;
        int behind = parentIsPage ? localBackdrop(v, parentEff) : parentEff;
        int eff = behind;
        GradientDrawable gd = currentGd(v);
        if (gd != null) {
            int fill = 0;
            try { android.content.res.ColorStateList csl = gd.getColor(); if (csl != null) fill = csl.getDefaultColor(); } catch (Exception ignored) {}
            int a = Color.alpha(fill);
            if (a > 0) {
                float af = a / 255f;
                int rgb = fill & 0xFFFFFF;
                int adj = ensureSurface(rgb, behind, af, MIN_SURFACE_CONTRAST);
                if (adj != rgb) {
                    try { gd.setColor((adj & 0xFFFFFF) | (a << 24)); } catch (Exception ignored) {}
                }
                eff = blendColor(adj, behind, af);
            }
        }
        boolean isPage = (eff == behind) && parentIsPage;
        LiquidOverlay ov = sOverlay.get(v);
        if (ov != null && ov.bodyAlpha > 0.004f) {
            eff = blendColor(ov.bodyColor, eff, ov.bodyAlpha);
            isPage = false;
        }
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            int cur = t.getCurrentTextColor();
            Integer base = sBaseText.get(t);
            Integer applied = sAppliedText.get(t);
            if (base == null || (applied != null && cur != applied)) {
                base = cur | 0xFF000000;
                sBaseText.put(t, base);
            }
            int tier = textTier(base);
            int col;
            if (tier == 2) col = ensureContrast(base, eff, 7.0);
            else if (tier == 1) col = ensureContrastRange(base, eff, MIN_TEXT_CONTRAST, 4.75);
            else col = ensureContrast(base, eff, 5.0);
            if (cur != col) t.setTextColor(col);
            sAppliedText.put(t, col);
            try {
                CharSequence cs = t.getText();
                if (cs instanceof android.text.Spanned) {
                    android.text.Spanned sp = (android.text.Spanned) cs;
                    android.text.style.ForegroundColorSpan[] spans = sp.getSpans(0, cs.length(), android.text.style.ForegroundColorSpan.class);
                    if (spans != null && spans.length > 0) {
                        boolean need = false;
                        int[] news = new int[spans.length];
                        for (int i = 0; i < spans.length; i++) {
                            int c0 = spans[i].getForegroundColor();
                            int c1 = ensureContrast(c0, eff, MIN_TEXT_CONTRAST);
                            news[i] = c1;
                            if (c1 != c0) need = true;
                        }
                        if (need) {
                            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(cs);
                            for (int i = 0; i < spans.length; i++) {
                                int a0 = sp.getSpanStart(spans[i]);
                                int b0 = sp.getSpanEnd(spans[i]);
                                int fl = sp.getSpanFlags(spans[i]);
                                sb.removeSpan(spans[i]);
                                sb.setSpan(new android.text.style.ForegroundColorSpan(news[i]), a0, b0, fl);
                            }
                            t.setText(sb);
                        }
                    }
                }
            } catch (Exception ignored) {}
            if (t instanceof android.widget.EditText) {
                android.widget.EditText et = (android.widget.EditText) t;
                int hcur = et.getHintTextColors() != null ? et.getHintTextColors().getDefaultColor() : 0xFF808080;
                Integer hb = sBaseHint.get(et);
                Integer happ = sAppliedHint.get(et);
                if (hb == null || (happ != null && hcur != happ)) {
                    hb = hcur | 0xFF000000;
                    sBaseHint.put(et, hb);
                }
                int hc = ensureContrast(hb, eff, MIN_HINT_CONTRAST);
                if (hcur != hc) et.setHintTextColor(hc);
                sAppliedHint.put(et, hc);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) readabilityWalk(g.getChildAt(i), eff, isPage, dark);
        }
    }

    public static Bitmap decode(String path, int req) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int s = 1;
            while (o.outWidth / s > req || o.outHeight / s > req) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Exception e) { return null; }
    }

    public static int extractWallpaperAccent(Context ctx) {
        try {
            String out = Shell.su("ls /data/system/users/0/wallpaper* 2>/dev/null");
            String path = null;
            for (String line : out.split("\n")) {
                line = line.trim();
                if (line.endsWith("/wallpaper")) { path = line; break; }
            }
            if (path == null) return 0;
            String tmp = "/data/local/tmp/wp_sw.bin";
            Shell.su("cat '" + path + "' > " + tmp + "; chmod 644 " + tmp);
            File f = new File(tmp);
            if (!f.exists() || f.length() < 1000) return 0;
            Bitmap bm = decode(tmp, 64);
            if (bm == null) return 0;
            int c = dominant(bm);
            bm.recycle();
            return c;
        } catch (Exception e) { return 0; }
    }


    private static Bitmap sWpSmall;
    private static long sWpSmallTime = 0;

    public static Bitmap wallpaperSmall(Context ctx) {
        long now = System.currentTimeMillis();
        if (sWpSmall != null && now - sWpSmallTime < 60000) return sWpSmall;
        try {
            String tmp = "/data/local/tmp/wp_sw.bin";
            File f = new File(tmp);
            if (!f.exists() || f.length() < 1000) {
                String out = Shell.su("ls /data/system/users/0/wallpaper* 2>/dev/null");
                String path = null;
                for (String line : out.split("\n")) { line = line.trim(); if (line.endsWith("/wallpaper")) { path = line; break; } }
                if (path == null) return sWpSmall;
                Shell.su("cat '" + path + "' > " + tmp + "; chmod 644 " + tmp);
            }
            if (!f.exists() || f.length() < 1000) return sWpSmall;
            Bitmap bm = decode(tmp, 24);
            if (bm == null) return sWpSmall;
            sWpSmall = bm;
            sWpSmallTime = now;
        } catch (Exception ignored) {}
        return sWpSmall;
    }

    private static long sWpTime = 0;
    private static int sWpDominant = 0, sWpAvg = 0;

    public static int[] wallpaperPalette(Context ctx) {
        long now = System.currentTimeMillis();
        if (sWpDominant != 0 && now - sWpTime < 60000) return new int[]{sWpDominant, sWpAvg};
        int[] p = readWallpaperPalette();
        if (p[0] != 0) { sWpDominant = p[0]; sWpAvg = p[1]; sWpTime = now; }
        return new int[]{sWpDominant, sWpAvg};
    }

    private static int[] readWallpaperPalette() {
        try {
            String out = Shell.su("ls /data/system/users/0/wallpaper* 2>/dev/null");
            String path = null;
            for (String line : out.split("\n")) {
                line = line.trim();
                if (line.endsWith("/wallpaper")) { path = line; break; }
            }
            if (path == null) return new int[]{0, 0};
            String tmp = "/data/local/tmp/wp_sw.bin";
            Shell.su("cat '" + path + "' > " + tmp + "; chmod 644 " + tmp);
            File f = new File(tmp);
            if (!f.exists() || f.length() < 1000) return new int[]{0, 0};
            Bitmap bm = decode(tmp, 64);
            if (bm == null) return new int[]{0, 0};
            int dom = dominant(bm);
            int avg = average(bm);
            bm.recycle();
            return new int[]{dom, avg};
        } catch (Exception e) { return new int[]{0, 0}; }
    }

    private static int average(Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight();
        long r = 0, g = 0, b = 0; int n = 0;
        int sy = Math.max(1, h / 32), sx = Math.max(1, w / 32);
        for (int y = 0; y < h; y += sy) {
            for (int x = 0; x < w; x += sx) {
                int p = bm.getPixel(x, y);
                r += Color.red(p); g += Color.green(p); b += Color.blue(p); n++;
            }
        }
        if (n == 0) return 0;
        return Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
    }

    private static int dominant(Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight();
        float[] hsv = new float[3];
        double[] score = new double[12];
        double[] sumH = new double[12], sumS = new double[12], sumV = new double[12];
        double ar = 0, ag = 0, ab = 0; int an = 0;
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                int px = bm.getPixel(x, y);
                Color.colorToHSV(px, hsv);
                if (hsv[2] > 0.08f) {
                    ar += Color.red(px); ag += Color.green(px); ab += Color.blue(px); an++;
                }
                if (hsv[1] < 0.08f || hsv[2] < 0.10f) continue;
                int b = ((int) (hsv[0] / 30f)) % 12;
                double wt = hsv[1] * hsv[2];
                score[b] += wt; sumH[b] += hsv[0] * wt; sumS[b] += hsv[1] * wt; sumV[b] += hsv[2] * wt;
            }
        }
        int best = -1; double bs = 0;
        for (int i = 0; i < 12; i++) if (score[i] > bs) { bs = score[i]; best = i; }
        if (best < 0) {
            if (an == 0) return 0;
            int avg = Color.rgb((int) (ar / an), (int) (ag / an), (int) (ab / an));
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.max(hsv[1], 0.55f);
            hsv[2] = Math.max(0.72f, Math.min(0.92f, hsv[2] * 1.6f + 0.25f));
            return Color.HSVToColor(hsv);
        }
        hsv[0] = (float) (sumH[best] / score[best]);
        hsv[1] = (float) (sumS[best] / score[best]);
        hsv[2] = (float) (sumV[best] / score[best]);
        hsv[1] = Math.max(hsv[1], 0.55f);
        hsv[2] = Math.max(0.72f, Math.min(0.92f, hsv[2]));
        return Color.HSVToColor(hsv);
    }
}
