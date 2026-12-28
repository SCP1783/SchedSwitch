package com.schedswitch.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Ui {
    public static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static Bitmap blurredBackdrop(Activity act) {
        try {
            View v = act.getWindow().getDecorView();
            int w = v.getWidth(), h = v.getHeight();
            if (w <= 0 || h <= 0) return null;
            int sw = Math.max(1, w / 8), sh = Math.max(1, h / 8);
            Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            c.scale(sw / (float) w, sh / (float) h);
            v.draw(c);
            int[] pix = new int[sw * sh];
            small.getPixels(pix, 0, sw, 0, 0, sw, sh);
            for (int i = 0; i < 3; i++) boxBlur(pix, sw, sh, 5);
            small.setPixels(pix, 0, sw, 0, 0, sw, sh);
            Bitmap out = Bitmap.createBitmap(Math.max(1, w / 2), Math.max(1, h / 2), Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(out);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            oc.drawBitmap(small, null, new Rect(0, 0, out.getWidth(), out.getHeight()), p);
            p.setColor(0x66000000);
            oc.drawRect(0, 0, out.getWidth(), out.getHeight(), p);
            small.recycle();
            return out;
        } catch (Exception e) { return null; }
    }

    private static void boxBlur(int[] pix, int w, int h, int r) {
        int[] src = pix.clone();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int a = 0, rr = 0, g = 0, b = 0, count = 0;
            for (int x = -r; x <= r; x++) {
                if (x >= 0 && x < w) { int c = src[row + x]; a += (c >>> 24); rr += (c >> 16) & 0xff; g += (c >> 8) & 0xff; b += c & 0xff; count++; }
            }
            for (int x = 0; x < w; x++) {
                pix[row + x] = ((a / count) << 24) | ((rr / count) << 16) | ((g / count) << 8) | (b / count);
                int xr = x + r + 1, xl = x - r;
                if (xr < w) { int c = src[row + xr]; a += (c >>> 24); rr += (c >> 16) & 0xff; g += (c >> 8) & 0xff; b += c & 0xff; count++; }
                if (xl >= 0) { int c = src[row + xl]; a -= (c >>> 24); rr -= (c >> 16) & 0xff; g -= (c >> 8) & 0xff; b -= c & 0xff; count--; }
            }
        }
        src = pix.clone();
        for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, b = 0, count = 0;
            for (int y = -r; y <= r; y++) {
                if (y >= 0 && y < h) { int c = src[y * w + x]; a += (c >>> 24); rr += (c >> 16) & 0xff; g += (c >> 8) & 0xff; b += c & 0xff; count++; }
            }
            for (int y = 0; y < h; y++) {
                int idx = y * w + x;
                pix[idx] = ((a / count) << 24) | ((rr / count) << 16) | ((g / count) << 8) | (b / count);
                int yr = y + r + 1, yl = y - r;
                if (yr < h) { int c = src[yr * w + x]; a += (c >>> 24); rr += (c >> 16) & 0xff; g += (c >> 8) & 0xff; b += c & 0xff; count++; }
                if (yl >= 0) { int c = src[yl * w + x]; a -= (c >>> 24); rr -= (c >> 16) & 0xff; g -= (c >> 8) & 0xff; b -= c & 0xff; count--; }
            }
        }
    }

    public static Dialog dialog(Context ctx, String title, String action, View.OnClickListener actionClick) {
        final Activity act = (ctx instanceof Activity) ? (Activity) ctx : null;
        // 支持的设备（Android 12+ 且系统开启背景模糊）走真实模糊，其余走快照模拟
        final boolean realBlur = act != null && Prefs.btnGlassOn(ctx) && GlassEngine.realBlurAvailable(ctx);
        final Bitmap backdrop = (!realBlur && act != null) ? blurredBackdrop(act) : null;
        Dialog d = new Dialog(ctx) {
            @Override public void show() {
                try {
                    Window w = getWindow();
                    if (realBlur && w != null) {
                        GlassEngine.applyWindowBlur(w, dp(getContext(), 24));
                    }
                    if ((realBlur || backdrop != null) && w != null) {
                        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                        w.setBackgroundDrawable(realBlur ? new ColorDrawable(0x66000000)
                                : new BitmapDrawable(getContext().getResources(), backdrop));
                        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                    }
                    ThemeUtil.applyAlphaToView(getWindow().getDecorView(), Prefs.effectiveAlpha(getContext()));
                    ThemeUtil.applyReadabilityTo(getWindow().getDecorView(), getContext());
                } catch (Exception ignored) {}
                super.show();
            }
        };
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(R.layout.dialog_base);
        Window w = d.getWindow();
        if (w != null) {
            if (realBlur) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setBackgroundDrawable(new ColorDrawable(0x66000000));
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            } else if (backdrop != null) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setBackgroundDrawable(new BitmapDrawable(ctx.getResources(), backdrop));
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            } else {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.9f), ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        }
        View root = d.findViewById(R.id.dlgRoot);
        if (root != null) root.setOnClickListener(v -> d.dismiss());
        View card = d.findViewById(R.id.dlgCard);
        if (card != null) card.setClickable(true);
        TextView t = d.findViewById(R.id.dlgTitle);
        t.setText(title);
        TextView a = d.findViewById(R.id.dlgAction);
        if (action != null) {
            a.setVisibility(View.VISIBLE);
            a.setText(action);
            a.setOnClickListener(actionClick);
        }
        return d;
    }

    public static LinearLayout body(Dialog d) { return d.findViewById(R.id.dlgBody); }

    public static void button(Dialog d, String text, boolean primary, View.OnClickListener click) {
        LinearLayout row = d.findViewById(R.id.dlgButtons);
        Context ctx = d.getContext();
        TextView b = new TextView(ctx);
        b.setText(text);
        b.setTextSize(13);
        int ph = dp(ctx, 16), pv = dp(ctx, 7);
        b.setPadding(ph, pv, ph, pv);
        b.setBackgroundResource(primary ? R.drawable.bg_pill : R.drawable.bg_pill2);
        b.setTextColor(ctx.getColor(primary ? R.color.accent : R.color.text_primary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(ctx, 8);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        row.addView(b);
    }

    public static LinearLayout row(Context ctx, String title, String sub, String status, boolean ok, String action, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(ctx, 11), dp(ctx, 9), dp(ctx, 11), dp(ctx, 9));
        r.setBackgroundResource(R.drawable.bg_dbtn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        r.setLayoutParams(lp);
        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(ctx);
        t.setText(title); t.setTextSize(13); t.setTextColor(ctx.getColor(R.color.text_primary));
        left.addView(t);
        if (sub != null) {
            TextView s = new TextView(ctx);
            s.setText(sub); s.setTextSize(11); s.setTextColor(ctx.getColor(R.color.text_secondary));
            left.addView(s);
        }
        r.addView(left);
        if (status != null) {
            TextView st = new TextView(ctx);
            st.setText(status); st.setTextSize(10);
            st.setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2));
            st.setBackgroundResource(ok ? R.drawable.bg_badge_ok : R.drawable.bg_badge_no);
            st.setTextColor(ctx.getColor(ok ? R.color.green : R.color.warn));
            r.addView(st);
        }
        if (action != null) {
            TextView a = new TextView(ctx);
            a.setText(action); a.setTextSize(11); a.setTextColor(ctx.getColor(R.color.accent));
            a.setPadding(dp(ctx, 8), 0, 0, 0);
            r.addView(a);
        }
        if (click != null) r.setOnClickListener(click);
        return r;
    }

    public static LinearLayout rowSel(Context ctx, String title, String sub, boolean selected, String action, View.OnClickListener click) {
        LinearLayout r = row(ctx, title, sub, selected ? ctx.getString(R.string.current) : null, selected, action, click);
        if (selected) {
            r.setBackgroundResource(R.drawable.bg_dbtn_sel);
            if (r.getChildCount() > 0 && r.getChildAt(0) instanceof LinearLayout) {
                LinearLayout left = (LinearLayout) r.getChildAt(0);
                if (left.getChildCount() > 0 && left.getChildAt(0) instanceof TextView)
                    ((TextView) left.getChildAt(0)).setTextColor(ctx.getColor(R.color.accent2));
            }
            String cur = ctx.getString(R.string.current);
            for (int i = 1; i < r.getChildCount(); i++) {
                View ch = r.getChildAt(i);
                if (ch instanceof TextView && cur.equals(((TextView) ch).getText().toString())) {
                    ch.setBackgroundResource(R.drawable.bg_chip_sel);
                    ((TextView) ch).setTextColor(ctx.getColor(R.color.accent2));
                }
            }
        }
        return r;
    }

    public static TextView text(Context ctx, String s, int sizeSp, int colorRes) {
        TextView t = new TextView(ctx);
        t.setText(s); t.setTextSize(sizeSp); t.setTextColor(ctx.getColor(colorRes));
        t.setLineSpacing(dp(ctx, 3), 1f);
        return t;
    }

    public static View.OnClickListener noop() { return v -> {}; }
}
