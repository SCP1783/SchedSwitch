package com.schedswitch.app;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends Activity {
    private static final int REQ_GALLERY = 101, REQ_FILE = 102;
    private boolean rootOk = false, accOk = false, batOk = false, autoOk = false, lockOk = false;
    private TextView tvLangSub, tvThemeSub, tvBgSub, tvAboutSub, tvAlphaVal, tvWAlphaVal;
    private android.widget.SeekBar sbAlpha, sbWAlpha;
    private android.widget.Switch swBtnAlpha, swWidgetAlpha, swGlass, swBtnGlass;

    private Switch swDyn;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean shizukuListening = false;
    private Dialog dlgRef;
    private final Shizuku.OnRequestPermissionResultListener shizukuListener = (code, result) -> {
        boolean ok = result == PackageManager.PERMISSION_GRANTED;
        if (ok) Prefs.setPrivMode(this, "shizuku");
        Toast.makeText(this, ok ? R.string.toast_shizuku_ok : R.string.toast_shizuku_no, Toast.LENGTH_SHORT).show();
        Dialog d = dlgRef;
        if (ok) {
            new Thread(() -> {
                Shell.probeCaps(this);
                h.post(() -> { if (d != null && d.isShowing()) buildPermBody(d); });
            }).start();
        } else if (d != null && d.isShowing()) {
            buildPermBody(d);
        }
    };

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(ThemeUtil.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Shell.init(this);
        try { Shizuku.addRequestPermissionResultListener(shizukuListener); shizukuListening = true; }
        catch (Throwable ignored) {}
        ThemeUtil.excludeFromRecents(this, Prefs.hideBg(this));
        setContentView(R.layout.activity_settings);
        tvLangSub = findViewById(R.id.tvLangSub);
        tvThemeSub = findViewById(R.id.tvThemeSub);
        tvBgSub = findViewById(R.id.tvBgSub);
        tvAboutSub = findViewById(R.id.tvAboutSub);
        tvAlphaVal = findViewById(R.id.tvAlphaVal);
        tvWAlphaVal = findViewById(R.id.tvWAlphaVal);
        sbAlpha = findViewById(R.id.sbAlpha);
        sbWAlpha = findViewById(R.id.sbWAlpha);
        setupSliders();
        swDyn = findViewById(R.id.swDyn);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.rowPerm).setOnClickListener(v -> showPermissionDialog());
        findViewById(R.id.rowWidget).setOnClickListener(v -> showAddWidgetDialog());
        findViewById(R.id.rowLang).setOnClickListener(v -> showLangDialog());
        findViewById(R.id.rowTheme).setOnClickListener(v -> showThemeDialog());
        findViewById(R.id.rowBg).setOnClickListener(v -> showBgDialog());
        findViewById(R.id.rowAbout).setOnClickListener(v -> showAboutDialog());
        swDyn.setChecked(Prefs.dyn(this));
        swDyn.setOnCheckedChangeListener((btn, val) -> onDynToggle(val));
        updateSubs();
        ThemeUtil.applyAlpha(this);
        recheck();
    }

    @Override protected void onResume() {
        super.onResume();
        ThemeUtil.apply(this);
        ThemeUtil.applyAlpha(this);
        updateSubs();
        ThemeUtil.applyAlpha(this);
        recheck();
    }

    @Override protected void onDestroy() {
        if (shizukuListening) {
            try { Shizuku.removeRequestPermissionResultListener(shizukuListener); } catch (Throwable ignored) {}
            shizukuListening = false;
        }
        super.onDestroy();
    }

    private void updateSubs() {
        String l = Prefs.lang(this);
        tvLangSub.setText("zh-CN".equals(l) ? getString(R.string.lang_zh) : "en".equals(l) ? getString(R.string.lang_en) : getString(R.string.lang_system));
        String t = Prefs.theme(this);
        tvThemeSub.setText("light".equals(t) ? getString(R.string.theme_light) : "dark".equals(t) ? getString(R.string.theme_dark) : getString(R.string.theme_system));
        tvBgSub.setText(Prefs.bgPath(this).isEmpty() ? getString(R.string.bg_none) : getString(R.string.bg_selected));
        String ver = "Beta1.0";
        try { PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0); ver = pi.versionName; } catch (Exception ignored) {}
        tvAboutSub.setText(getString(R.string.about_ver, ver));
    }

    private void recheck() {
        new Thread(() -> {
            final boolean shizukuMode = "shizuku".equals(Prefs.privMode(this));
            final boolean r = shizukuMode ? Shell.shizukuGranted() : Shell.hasRoot();
            final boolean a = isAccOn();
            final boolean bt = isBatIgnored();
            final boolean au = Prefs.manualAuto(this) || detectAuto();
            final boolean lk = Prefs.manualLock(this) || detectLock();
            h.post(() -> { rootOk = r; accOk = a; batOk = bt; autoOk = au; lockOk = lk; });
        }).start();
    }

    private boolean isAccOn() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains(getPackageName());
        } catch (Exception e) { return false; }
    }
    private boolean isBatIgnored() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) { return false; }
    }
    private boolean detectAuto() {
        String out = Shell.su("grep -rl " + getPackageName() + " /data/data/com.miui.securitycenter/shared_prefs /data/data/com.miui.securitycenter/databases 2>/dev/null | head -1");
        return out != null && out.trim().length() > 0;
    }
    private boolean detectLock() {
        String out = Shell.su("grep -rl " + getPackageName() + " /data/data/com.miui.home/shared_prefs /data/data/com.miui.home/databases 2>/dev/null | head -1");
        return out != null && out.trim().length() > 0;
    }

    private void onDynToggle(final boolean on) {
        if (!on) { Prefs.setDyn(this, false, 0); recreate(); return; }
        new Thread(() -> {
            final boolean r = Shell.hasRoot();
            if (!r) {
                h.post(() -> { swDyn.setChecked(false); Toast.makeText(this, R.string.toast_dyn_no_root, Toast.LENGTH_SHORT).show(); });
                return;
            }
            final int c = ThemeUtil.extractWallpaperAccent(this);
            h.post(() -> {
                if (c == 0) {
                    swDyn.setChecked(false);
                    Prefs.setDyn(this, false, 0);
                    Toast.makeText(this, R.string.toast_dyn_fail, Toast.LENGTH_SHORT).show();
                } else {
                    Prefs.setDyn(this, true, c);
                    Toast.makeText(this, R.string.toast_dyn_ok, Toast.LENGTH_SHORT).show();
                    WidgetRenderer.refreshAll(this);
                    recreate();
                }
            });
        }).start();
    }

    private void showPermissionDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.perm_title), getString(R.string.perm_recheck), null);
        dlgRef = d;
        d.findViewById(R.id.dlgAction).setOnClickListener(v -> {
            recheck();
            new Thread(() -> {
                Shell.probeCaps(this);
                h.post(() -> { if (d.isShowing()) buildPermBody(d); });
            }).start();
        });
        buildPermBody(d);
        Ui.button(d, Prefs.hideBg(this) ? getString(R.string.hide_bg_on) : getString(R.string.hide_bg_off), true, v -> onHideBgClick(d));
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void buildPermBody(Dialog d) {
        LinearLayout body = Ui.body(d);
        body.removeAllViews();
        String mode = Prefs.privMode(this);
        boolean rootActive = rootOk && !"shizuku".equals(mode);
        boolean shizukuGranted = Shell.shizukuGranted();
        boolean shizukuActive = shizukuGranted && "shizuku".equals(mode);
        body.addView(permRow(d, getString(R.string.perm_root), rootActive, v -> {
            Prefs.setPrivMode(this, "root");
            rootOk = Shell.hasRoot();
            Toast.makeText(this, rootOk ? R.string.toast_root_ok : R.string.toast_root_no, Toast.LENGTH_SHORT).show();
            buildPermBody(d);
        }, false, null, rootActive ? null : ("shizuku".equals(mode) ? getString(R.string.perm_switch) : getString(R.string.perm_use))));
        String szSub = null;
        int szSubColor = R.color.text_secondary;
        if (shizukuGranted) {
            String caps = Shell.lastCaps(this);
            if (caps.isEmpty()) {
                szSub = getString(R.string.caps_probing);
                new Thread(() -> {
                    Shell.probeCaps(this);
                    h.post(() -> { if (d.isShowing()) buildPermBody(d); });
                }).start();
            } else {
                szSub = Shell.capsSummary(this, caps);
                if (Shell.capsNoneOn(caps)) szSub = szSub + getString(R.string.caps_none_suffix);
                szSubColor = Shell.capsAllOn(caps) ? R.color.text_secondary : R.color.warn;
            }
        }
        body.addView(permRowSub(d, getString(R.string.perm_shizuku), shizukuActive, szSub, szSubColor, v -> {
            Prefs.setPrivMode(this, "shizuku");
            if (Shell.shizukuGranted()) {
                Toast.makeText(this, R.string.toast_shizuku_ok, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    Shell.probeCaps(this);
                    h.post(() -> { if (d.isShowing()) buildPermBody(d); });
                }).start();
            } else if (!Shell.shizukuInstalled()) {
                Toast.makeText(this, R.string.toast_shizuku_missing, Toast.LENGTH_LONG).show();
            } else if (!Shell.shizukuAvailable()) {
                Toast.makeText(this, R.string.toast_shizuku_not_started, Toast.LENGTH_LONG).show();
            } else {
                Shell.requestShizuku();
            }
            h.postDelayed(() -> { if (d.isShowing()) buildPermBody(d); }, 800);
        }, false, null, shizukuActive ? null : (shizukuGranted ? getString(R.string.perm_use) : getString(R.string.perm_grant))));
        body.addView(permRow(d, getString(R.string.perm_acc), accOk, v -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { Toast.makeText(this, R.string.toast_no_acc, Toast.LENGTH_SHORT).show(); }
        }, false, null));
        body.addView(permRow(d, getString(R.string.perm_bat), batOk, v -> {
            try {
                if (!batOk) startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
                else startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e) { Toast.makeText(this, R.string.toast_no_bat, Toast.LENGTH_SHORT).show(); }
        }, false, null));
        body.addView(permRow(d, getString(R.string.perm_auto), autoOk, v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
            Toast.makeText(this, R.string.toast_no_auto, Toast.LENGTH_SHORT).show();
        }, true, v -> { Prefs.setManualAuto(this, true); autoOk = true; Toast.makeText(this, R.string.toast_manual, Toast.LENGTH_SHORT).show(); buildPermBody(d); }));
        body.addView(permRow(d, getString(R.string.perm_lock), lockOk, v -> {
            Toast.makeText(this, R.string.toast_no_lock, Toast.LENGTH_SHORT).show();
        }, true, v -> { Prefs.setManualLock(this, true); lockOk = true; Toast.makeText(this, R.string.toast_manual, Toast.LENGTH_SHORT).show(); buildPermBody(d); }));
    }

    private LinearLayout permRow(Dialog d, String title, boolean ok, View.OnClickListener goSet, boolean manual, View.OnClickListener onManual) {
        return permRow(d, title, ok, goSet, manual, onManual, null);
    }

    private LinearLayout permRow(Dialog d, String title, boolean ok, View.OnClickListener goSet, boolean manual, View.OnClickListener onManual, String customAction) {
        return permRowSub(d, title, ok, null, R.color.text_secondary, goSet, manual, onManual, customAction);
    }

    private LinearLayout permRowSub(Dialog d, String title, boolean ok, String sub, int subColor, View.OnClickListener goSet, boolean manual, View.OnClickListener onManual, String customAction) {
        Context ctx = d.getContext();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 9), Ui.dp(ctx, 11), Ui.dp(ctx, 9));
        box.setBackgroundResource(R.drawable.bg_dbtn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(ctx, 6);
        box.setLayoutParams(lp);
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t = new TextView(ctx);
        t.setText(title); t.setTextSize(13); t.setTextColor(ctx.getColor(R.color.text_primary));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = new TextView(ctx);
        st.setText(ok ? R.string.perm_on : R.string.perm_off);
        st.setTextSize(10);
        st.setPadding(Ui.dp(ctx, 7), Ui.dp(ctx, 2), Ui.dp(ctx, 7), Ui.dp(ctx, 2));
        st.setBackgroundResource(ok ? R.drawable.bg_badge_ok : R.drawable.bg_badge_no);
        st.setTextColor(ctx.getColor(ok ? R.color.green : R.color.warn));
        r.addView(st);
        if (customAction != null) {
            TextView go = new TextView(ctx);
            go.setText(customAction); go.setTextSize(11); go.setTextColor(ctx.getColor(R.color.accent));
            go.setPadding(Ui.dp(ctx, 8), 0, 0, 0);
            go.setOnClickListener(goSet);
            r.addView(go);
        } else if (!ok) {
            TextView go = new TextView(ctx);
            go.setText(R.string.go_set); go.setTextSize(11); go.setTextColor(ctx.getColor(R.color.accent));
            go.setPadding(Ui.dp(ctx, 8), 0, 0, 0);
            go.setOnClickListener(goSet);
            r.addView(go);
            if (manual) {
                TextView m = new TextView(ctx);
                m.setText(R.string.manual_ok); m.setTextSize(11); m.setTextColor(ctx.getColor(R.color.accent));
                m.setPadding(Ui.dp(ctx, 8), 0, 0, 0);
                m.setOnClickListener(onManual);
                r.addView(m);
            }
        }
        if (sub != null && !sub.isEmpty()) {
            TextView sv = new TextView(ctx);
            sv.setText(sub);
            sv.setTextSize(11);
            sv.setTextColor(ctx.getColor(subColor));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.topMargin = Ui.dp(ctx, 4);
            box.addView(sv, sp);
        }
        return box;
    }

    private void onHideBgClick(Dialog d) {
        if (Prefs.hideBg(this)) {
            Prefs.setHideBg(this, false);
            Toast.makeText(this, R.string.toast_hide_off, Toast.LENGTH_SHORT).show();
            SchedulerService.ensure(this);
            d.dismiss();
            showPermissionDialog();
            return;
        }
        new Thread(() -> {
            final boolean shizukuMode = "shizuku".equals(Prefs.privMode(this));
            final boolean r = shizukuMode ? Shell.shizukuGranted() : Shell.hasRoot();
            final boolean a = isAccOn();
            final boolean bt = isBatIgnored();
            final boolean au = Prefs.manualAuto(this) || detectAuto();
            final boolean lk = Prefs.manualLock(this) || detectLock();
            final List<String> miss = new ArrayList<>();
            if (!r) miss.add(getString(shizukuMode ? R.string.perm_shizuku : R.string.perm_root));
            if (!a) miss.add(getString(R.string.perm_acc));
            if (!bt) miss.add(getString(R.string.perm_bat));
            if (!au) miss.add(getString(R.string.perm_auto));
            if (!lk) miss.add(getString(R.string.perm_lock));
            h.post(() -> {
                rootOk = r; accOk = a; batOk = bt; autoOk = au; lockOk = lk;
                if (!miss.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < miss.size(); i++) { if (i > 0) sb.append("、"); sb.append(miss.get(i)); }
                    Toast.makeText(this, getString(R.string.toast_need5, miss.size(), sb.toString()), Toast.LENGTH_LONG).show();
                    buildPermBody(d);
                } else {
                    Prefs.setHideBg(this, true);
                    Toast.makeText(this, R.string.toast_hide_on, Toast.LENGTH_SHORT).show();
                    SchedulerService.ensure(this);
                    d.dismiss();
                    showPermissionDialog();
                }
            });
        }).start();
    }

    private void showAddWidgetDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.add_widget), null, null);
        LinearLayout body = Ui.body(d);
        final String[] titles = {getString(R.string.w_4x1), getString(R.string.w_2x2), getString(R.string.w_2x2v), getString(R.string.w_4x2)};
        final String[] subs = {getString(R.string.w_4x1_d), getString(R.string.w_2x2_d), getString(R.string.w_2x2v_d), getString(R.string.w_4x2_d)};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            body.addView(Ui.row(this, titles[i], subs[i], null, true, getString(R.string.add_arrow), v -> { requestPin(idx); d.dismiss(); }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void requestPin(int idx) {
        Class<?>[] cls = {Widget4x1.class, Widget2x2.class, Widget2x2V.class, Widget4x2.class};
        try {
            ComponentName cn = new ComponentName(this, cls[idx]);
            boolean ok = AppWidgetManager.getInstance(this).requestPinAppWidget(cn, null, null);
            if (!ok) showPinFallback();
        } catch (Exception e) {
            Toast.makeText(this, "请长按桌面空白 → 添加小部件 → 调度切换", Toast.LENGTH_LONG).show();
        }
    }

    private void showPinFallback() {
        final Dialog d = Ui.dialog(this, getString(R.string.add_widget), null, null);
        Ui.body(d).addView(Ui.text(this, getString(R.string.pin_fallback), 13, R.color.text_primary));
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void showLangDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.lang), null, null);
        LinearLayout body = Ui.body(d);
        final String[] keys = {"system", "zh-CN", "en"};
        final String[] names = {getString(R.string.lang_system), getString(R.string.lang_zh), getString(R.string.lang_en)};
        final String cur = Prefs.lang(this);
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            body.addView(Ui.rowSel(this, names[i], null, k.equals(cur), null, v -> {
                Prefs.setLang(this, k); d.dismiss();
                new Thread(() -> {
                    Lang.syncLauncherIcon(getApplicationContext());
                    h.post(this::recreate);
                }).start();
            }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void showThemeDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.theme), null, null);
        LinearLayout body = Ui.body(d);
        final String[] keys = {"system", "light", "dark"};
        final String[] names = {getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)};
        final String cur = Prefs.theme(this);
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            body.addView(Ui.rowSel(this, names[i], null, k.equals(cur), null, v -> {
                Prefs.setTheme(this, k); WidgetRenderer.refreshAll(this); d.dismiss(); recreate();
            }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void tintSeek(android.widget.SeekBar sb) {
        int a2 = getColor(R.color.accent2);
        try {
            android.graphics.drawable.Drawable pd = sb.getProgressDrawable();
            if (pd != null) { pd = pd.mutate(); pd.setColorFilter(a2, android.graphics.PorterDuff.Mode.SRC_IN); sb.setProgressDrawable(pd); }
            sb.setThumbTintList(android.content.res.ColorStateList.valueOf(a2));
        } catch (Exception ignored) {}
    }

    private void setupSliders() {
        tvAlphaVal.setTextColor(getColor(R.color.accent2));
        tvWAlphaVal.setTextColor(getColor(R.color.accent2));
        swBtnAlpha = findViewById(R.id.swBtnAlpha);
        swWidgetAlpha = findViewById(R.id.swWidgetAlpha);
        swGlass = findViewById(R.id.swGlass);
        swBtnGlass = findViewById(R.id.swBtnGlass);
        tintSeek(sbAlpha);
        tintSeek(sbWAlpha);

        sbAlpha.setMax(99);
        sbAlpha.setProgress(Math.max(0, Math.min(99, Math.round(Prefs.alpha(this) * 100) - 1)));
        tvAlphaVal.setText(getString(R.string.alpha_sub, sbAlpha.getProgress() + 1));
        sbAlpha.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                int v = p + 1;
                tvAlphaVal.setText(getString(R.string.alpha_sub, v));
                Prefs.setAlpha(SettingsActivity.this, v / 100f);
                ThemeUtil.applyAlpha(SettingsActivity.this);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        sbWAlpha.setMax(99);
        sbWAlpha.setProgress(Math.max(0, Math.min(99, Math.round(Prefs.widgetAlpha(this) * 100) - 1)));
        tvWAlphaVal.setText(getString(R.string.alpha_sub, sbWAlpha.getProgress() + 1));
        sbWAlpha.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                int v = p + 1;
                tvWAlphaVal.setText(getString(R.string.alpha_sub, v));
                Prefs.setWidgetAlpha(SettingsActivity.this, v / 100f);
                WidgetRenderer.refreshAll(SettingsActivity.this);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        swBtnGlass.setChecked(Prefs.btnGlassOn(this));
        swBtnGlass.setOnCheckedChangeListener((btn, val) -> {
            Prefs.setBtnGlassOn(this, val);
            syncSliderState();
            ThemeUtil.applyAlpha(this);
        });
        swBtnAlpha.setChecked(Prefs.btnAlphaOn(this));
        swBtnAlpha.setOnCheckedChangeListener((btn, val) -> {
            Prefs.setBtnAlphaOn(this, val);
            syncSliderState();
            ThemeUtil.applyAlpha(this);
        });
        swWidgetAlpha.setChecked(Prefs.widgetAlphaOn(this));
        swWidgetAlpha.setOnCheckedChangeListener((btn, val) -> {
            Prefs.setWidgetAlphaOn(this, val);
            syncSliderState();
            WidgetRenderer.refreshAll(this);
        });
        swGlass.setChecked(Prefs.glassOn(this));
        swGlass.setOnCheckedChangeListener((btn, val) -> {
            Prefs.setGlassOn(this, val);
            syncSliderState();
            WidgetRenderer.refreshAll(this);
        });
        syncSliderState();
    }

    private void syncSliderState() {
        boolean a = Prefs.btnAlphaOn(this);
        sbAlpha.setVisibility(a ? View.VISIBLE : View.GONE);
        boolean w = Prefs.widgetAlphaOn(this);
        sbWAlpha.setVisibility(w ? View.VISIBLE : View.GONE);
    }

    private void showBgDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.bg_pick_title), null, null);
        LinearLayout body = Ui.body(d);
        body.addView(Ui.row(this, getString(R.string.bg_gallery), getString(R.string.bg_gallery_sub), null, true, "›", v -> {
            d.dismiss();
            try {
                Intent i = new Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                i.setType("image/*");
                startActivityForResult(i, REQ_GALLERY);
            } catch (Exception e) { Toast.makeText(this, R.string.toast_bg_fail, Toast.LENGTH_SHORT).show(); }
        }));
        body.addView(Ui.row(this, getString(R.string.bg_files), getString(R.string.bg_files_sub), null, true, "›", v -> {
            d.dismiss();
            try {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, REQ_FILE);
            } catch (Exception e) { Toast.makeText(this, R.string.toast_bg_fail, Toast.LENGTH_SHORT).show(); }
        }));
        body.addView(Ui.row(this, getString(R.string.bg_third), getString(R.string.bg_third_sub), null, true, "›", v -> { d.dismiss(); showThirdPartyPicker(); }));
        if (!Prefs.bgPath(this).isEmpty()) {
            String m = Prefs.bgMode(this);
            String ms = "center".equals(m) ? getString(R.string.mode_center_s) : "stretch".equals(m) ? getString(R.string.mode_stretch_s) : getString(R.string.mode_crop_s);
            body.addView(Ui.row(this, getString(R.string.bg_mode_row), ms, null, true, "›", v -> { d.dismiss(); showBgModeDialog(); }));
            body.addView(Ui.row(this, getString(R.string.bg_restore), null, null, true, null, v -> {
                d.dismiss();
                new File(getFilesDir(), "bg.jpg").delete();
                Prefs.setBgPath(this, "");
                Toast.makeText(this, R.string.toast_bg_reset, Toast.LENGTH_SHORT).show();
                recreate();
            }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private void showBgModeDialog() {
        String path = Prefs.bgPath(this);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int iw = o.outWidth, ih = o.outHeight;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        final Dialog d = Ui.dialog(this, getString(R.string.bg_mode_title), null, null);
        LinearLayout body = Ui.body(d);
        body.addView(Ui.text(this, getString(R.string.bg_mode_info, dm.widthPixels, dm.heightPixels, iw, ih), 12, R.color.text_secondary));
        final String cur = Prefs.bgMode(this);
        final String[] keys = {"crop", "center", "stretch"};
        final String[] names = {getString(R.string.mode_crop), getString(R.string.mode_center), getString(R.string.mode_stretch)};
        final String[] subs = {getString(R.string.mode_crop_d), getString(R.string.mode_center_d), getString(R.string.mode_stretch_d)};
        for (int i = 0; i < 3; i++) {
            final String k = keys[i];
            body.addView(Ui.rowSel(this, names[i], subs[i], k.equals(cur), null, v -> {
                Prefs.setBgMode(this, k);
                d.dismiss();
                recreate();
            }));
        }
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        d.show();
    }

    private void showThirdPartyPicker() {
        final List<ResolveInfo> list = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        try {
            Intent probe = new Intent(Intent.ACTION_GET_CONTENT);
            probe.addCategory(Intent.CATEGORY_OPENABLE);
            probe.setType("image/*");
            List<ResolveInfo> ris = getPackageManager().queryIntentActivities(probe, 0);
            for (ResolveInfo ri : ris) {
                if (ri.activityInfo == null) continue;
                String p = ri.activityInfo.packageName;
                if (p.equals(getPackageName()) || pkgs.contains(p)) continue;
                pkgs.add(p);
                labels.add(String.valueOf(ri.loadLabel(getPackageManager())));
            }
        } catch (Exception ignored) {}
        if (pkgs.isEmpty()) { Toast.makeText(this, R.string.toast_no_fm, Toast.LENGTH_SHORT).show(); return; }
        final Dialog d = Ui.dialog(this, getString(R.string.bg_third), null, null);
        LinearLayout body = Ui.body(d);
        for (int i = 0; i < pkgs.size(); i++) {
            final String pkg = pkgs.get(i);
            body.addView(Ui.row(this, labels.get(i), pkg, null, true, "›", v -> {
                d.dismiss();
                try {
                    Intent i2 = new Intent(Intent.ACTION_GET_CONTENT);
                    i2.addCategory(Intent.CATEGORY_OPENABLE);
                    i2.setType("image/*");
                    i2.setPackage(pkg);
                    startActivityForResult(i2, REQ_FILE);
                } catch (Exception e) { Toast.makeText(this, R.string.toast_bg_fail, Toast.LENGTH_SHORT).show(); }
            }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            InputStream in = getContentResolver().openInputStream(data.getData());
            if (in == null) { Toast.makeText(this, R.string.toast_bg_fail, Toast.LENGTH_SHORT).show(); return; }
            File out = new File(getFilesDir(), "bg.jpg");
            FileOutputStream fo = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.close(); in.close();
            Prefs.setBgPath(this, out.getAbsolutePath());
            Prefs.setBgMode(this, "crop");
            showBgModeDialog();
        } catch (Exception e) {
            Toast.makeText(this, R.string.toast_bg_fail, Toast.LENGTH_SHORT).show();
        }
    }

    private void showAboutDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.about), null, null);
        LinearLayout body = Ui.body(d);
        String ver = "Beta1.0";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        TextView tv = Ui.text(this, getString(R.string.app_name) + " " + getString(R.string.about_ver, ver) + "\n\n" + getString(R.string.about_msg) + "\n\n" + getString(R.string.about_author), 13, R.color.text_primary);
        body.addView(tv);
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }
}
