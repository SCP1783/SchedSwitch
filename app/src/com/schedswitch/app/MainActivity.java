package com.schedswitch.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private TextView tvCurrent, tvAutoSub, tvStatus, tvLive, tvCaps;
    private LinearLayout tileA, tileB, tileC, tileD;
    private String profile = Profiles.B;
    private boolean rootOk = false;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(ThemeUtil.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Shell.init(this);
        ThemeUtil.excludeFromRecents(this, Prefs.hideBg(this));
        setContentView(R.layout.activity_main);
        tvCurrent = findViewById(R.id.tvCurrent);
        tvAutoSub = findViewById(R.id.tvAutoSub);
        tvStatus = findViewById(R.id.tvStatus);
        tvLive = findViewById(R.id.tvLive);
        tvCaps = findViewById(R.id.tvCaps);
        tileA = findViewById(R.id.tileA);
        tileB = findViewById(R.id.tileB);
        tileC = findViewById(R.id.tileC);
        tileD = findViewById(R.id.tileD);
        View.OnClickListener tl = v -> {
            String k = v.getId() == R.id.tileA ? Profiles.A : v.getId() == R.id.tileB ? Profiles.B : v.getId() == R.id.tileC ? Profiles.C : Profiles.D;
            applyProfile(k);
        };
        tileA.setOnClickListener(tl);
        tileB.setOnClickListener(tl);
        tileC.setOnClickListener(tl);
        tileD.setOnClickListener(tl);
        findViewById(R.id.btnGear).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.chipNow).setOnClickListener(v -> Toast.makeText(this, R.string.toast_imm, Toast.LENGTH_SHORT).show());
        findViewById(R.id.chipLock).setOnClickListener(v -> Toast.makeText(this, R.string.toast_lock, Toast.LENGTH_SHORT).show());
        findViewById(R.id.chipTimer).setOnClickListener(v -> Toast.makeText(this, R.string.toast_timerhint, Toast.LENGTH_SHORT).show());
        findViewById(R.id.chipAuto).setOnClickListener(v -> {
            boolean nv = !Prefs.autoMode(this);
            Prefs.setAutoMode(this, nv);
            updateUi();
            Toast.makeText(this, nv ? R.string.toast_auto_on : R.string.toast_auto_off, Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.t15).setOnClickListener(v -> applyTimer(15));
        findViewById(R.id.t30).setOnClickListener(v -> applyTimer(30));
        findViewById(R.id.t60).setOnClickListener(v -> applyTimer(60));
        findViewById(R.id.t120).setOnClickListener(v -> applyTimer(120));
        findViewById(R.id.tCustom).setOnClickListener(v -> showCustomTimeDialog());
        findViewById(R.id.boxAuto).setOnClickListener(v -> startActivity(new Intent(this, AppSelectActivity.class)));

        String st = Shell.readState();
        profile = Profiles.valid(st) ? st : Prefs.profile(this);
        updateUi();
        if (getIntent() != null && getIntent().getBooleanExtra("open_timer", false)) {
            getIntent().removeExtra("open_timer");
            h.postDelayed(this::showCustomTimeDialog, 300);
        }
        new Thread(() -> {
            Lang.syncLauncherIcon(getApplicationContext());
            final boolean r = !Shell.activeMode(this).isEmpty();
            Shell.probeCaps(this);
            runOnUiThread(() -> { rootOk = r; updateUi(); });
        }).start();
        WidgetRenderer.refreshAll(this);
        SchedulerService.ensure(this);
    }

    @Override protected void onResume() {
        super.onResume();
        ThemeUtil.excludeFromRecents(this, Prefs.hideBg(this));
        String st = Shell.readState();
        if (Profiles.valid(st)) profile = st;
        ThemeUtil.applyBackground(this);
        updateUi();
        WidgetRenderer.refreshAll(this);
        new Thread(() -> {
            Shell.probeCaps(this);
            runOnUiThread(this::updateUi);
        }).start();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_timer", false)) {
            intent.removeExtra("open_timer");
            h.postDelayed(this::showCustomTimeDialog, 300);
        }
    }

    private void showCustomTimeDialog() {
        final Dialog d = Ui.dialog(this, getString(R.string.time_title), null, null);
        final EditText et = new EditText(this);
        et.setHint(R.string.time_hint);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setTextColor(getColor(R.color.text_primary));
        et.setHintTextColor(getColor(R.color.input_hint));
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        Ui.body(d).addView(et);
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        Ui.button(d, getString(R.string.ok), true, v -> {
            String s = et.getText().toString().trim();
            int mins;
            try { mins = Integer.parseInt(s); } catch (Exception e) { mins = 0; }
            if (mins < 1 || mins > 1440) { Toast.makeText(this, R.string.toast_time_invalid, Toast.LENGTH_SHORT).show(); return; }
            d.dismiss();
            applyTimer(mins);
        });
        d.show();
    }

    private void applyProfile(final String key) {
        new Thread(() -> {
            final String caps = Shell.switchEx(key, 0);
            if (caps.isEmpty()) {
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.toast_tune_fail, Toast.LENGTH_LONG).show();
                    updateUi();
                });
                return;
            }
            String st = Shell.readState();
            final String now = Profiles.valid(st) ? st : key;
            final String capMsg = Shell.switchCapsMsg(this, caps);
            runOnUiThread(() -> {
                profile = now;
                Prefs.setProfile(this, now);
                Prefs.clearTimer(this);
                updateUi();
                WidgetRenderer.refreshAll(this);
                SchedulerService.ensure(this);
                if (capMsg != null) Toast.makeText(this, capMsg, Toast.LENGTH_LONG).show();
                else Toast.makeText(this, getString(R.string.toast_switched, Profiles.title(this, now)), Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    private void applyTimer(final int mins) {
        new Thread(() -> {
            final String caps = Shell.switchEx(Profiles.C, mins * 60);
            final String capMsg = caps.isEmpty() ? null : Shell.switchCapsMsg(this, caps);
            runOnUiThread(() -> {
                if (caps.isEmpty()) { Toast.makeText(this, R.string.toast_tune_fail, Toast.LENGTH_LONG).show(); return; }
                profile = Profiles.C;
                Prefs.setProfile(this, Profiles.C);
                Prefs.setDeadlineMs(this, System.currentTimeMillis() + mins * 60000L);
                Prefs.setTimerProfile(this, Profiles.C);
                updateUi();
                WidgetRenderer.refreshAll(this);
                SchedulerService.ensure(this);
                if (capMsg != null) Toast.makeText(this, capMsg, Toast.LENGTH_LONG).show();
                else Toast.makeText(this, getString(R.string.toast_timer, mins), Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    private boolean isAccessibilityOn() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains(getPackageName());
        } catch (Exception e) { return false; }
    }

    private String readSwappiness() {
        String s = Shell.readFile("/proc/sys/vm/swappiness");
        return s.isEmpty() ? "-" : s;
    }
    private String readSched() {
        String s = Shell.readFile("/sys/block/mmcblk0/queue/scheduler");
        int a = s.indexOf('['), b = s.indexOf(']');
        return (a >= 0 && b > a) ? s.substring(a + 1, b) : "-";
    }

    private void styleChip(int id, boolean on) {
        View v = findViewById(id);
        v.setBackgroundResource(on ? R.drawable.bg_chip_sel : R.drawable.bg_chip);
        ((TextView) v).setTextColor(getColor(on ? R.color.accent2 : R.color.text_primary));
    }

    private void updateUi() {
        tvCurrent.setText(getString(R.string.cur_prefix) + Profiles.title(this, profile));
        int[] ids = {R.id.tileA, R.id.tileB, R.id.tileC, R.id.tileD};
        for (int i = 0; i < 4; i++) {
            View t = findViewById(ids[i]);
            boolean sel = Profiles.KEYS[i].equals(profile);
            t.setBackgroundResource(sel ? R.drawable.bg_tile_sel : R.drawable.bg_tile);
            if (t instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) t;
                for (int j = 0; j < g.getChildCount(); j++) {
                    View ch = g.getChildAt(j);
                    if (ch instanceof TextView) {
                        ((TextView) ch).setTextColor(getColor(sel ? (j == 0 ? R.color.accent2 : R.color.text_secondary) : (j == 0 ? R.color.text_primary : R.color.text_secondary)));
                    }
                }
            }
        }
        long dlNow = Shell.readDeadlineSec() * 1000L;
        styleChip(R.id.chipAuto, Prefs.autoMode(this));
        styleChip(R.id.chipTimer, dlNow > System.currentTimeMillis());
        Set<String> sel = Prefs.selected(this);
        tvAutoSub.setText(getString(R.string.auto_sub, sel.size()) + (Prefs.autoMode(this) ? "" : getString(R.string.auto_paused)));
        boolean acc = isAccessibilityOn();
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        boolean shizukuMode = "shizuku".equals(Prefs.privMode(this));
        String s1 = getString(shizukuMode ? (rootOk ? R.string.shizuku_ok : R.string.shizuku_no) : (rootOk ? R.string.root_ok : R.string.root_no));
        ssb.append(s1);
        ssb.setSpan(new ForegroundColorSpan(ThemeUtil.statusColor(this, rootOk)), 0, s1.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.append(" · ");
        int p2 = ssb.length();
        String s2 = getString(acc ? R.string.acc_ok : R.string.acc_no);
        ssb.append(s2);
        ssb.setSpan(new ForegroundColorSpan(ThemeUtil.statusColor(this, acc)), p2, p2 + s2.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tvStatus.setText(ssb);
        tvStatus.setTextColor(ThemeUtil.isDark(this) ? 0xFFF2F4F8 : 0xFF1A1A1A);
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.live_fmt, Shell.readCapGhz(), WidgetRenderer.readCpuCurGhz(), readSwappiness(), readSched()));
        long dl = Shell.readDeadlineSec() * 1000L;
        if (dl > System.currentTimeMillis()) {
            long left = (dl - System.currentTimeMillis()) / 1000L;
            sb.append(getString(R.string.live_timer, (left / 60) + ":" + String.format(Locale.US, "%02d", left % 60)));
        }
        tvLive.setText(sb.toString());
        tvLive.setTextColor(ThemeUtil.isDark(this) ? 0xFFF2F4F8 : 0xFF1A1A1A);
        String caps = Shell.lastCaps(this);
        String capSum = Shell.capsSummary(this, caps);
        if (capSum.isEmpty()) {
            tvCaps.setVisibility(View.GONE);
        } else {
            tvCaps.setVisibility(View.VISIBLE);
            tvCaps.setText(capSum);
            boolean allOk = Shell.capsAllOn(caps);
            boolean none = Shell.capsNoneOn(caps);
            tvCaps.setTextColor(allOk ? (ThemeUtil.isDark(this) ? 0xFFF2F4F8 : 0xFF1A1A1A) : getColor(R.color.warn));
            if (none) tvCaps.setText(capSum + getString(R.string.caps_none_suffix));
        }
        ThemeUtil.applyAccent(this, ThemeUtil.adaptiveAccent(this));
        ThemeUtil.applyBgText(this);
        ThemeUtil.applyAlpha(this);
        ThemeUtil.applyReadability(this);
    }
}
