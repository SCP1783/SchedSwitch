package com.schedswitch.app;

import android.app.Activity;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AppSelectActivity extends Activity {
    static class AppItem {
        String label, pkg;
        boolean system;
        long installTime, updateTime, lastUsed;
    }

    private final List<AppItem> all = new ArrayList<>();
    private final List<AppItem> visible = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private final Map<String, Long> recent = new HashMap<>();
    private Set<String> selected;
    private Set<String> hidden;
    private boolean showSystem;
    private JSONArray filters;
    private String activeFilter = "";
    private String query = "";
    private AppAdapter adapter;
    private ListView lv;
    private TextView tvCount;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(ThemeUtil.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_apps);
        ThemeUtil.apply(this);
        ThemeUtil.applyAlpha(this);
        selected = Prefs.selected(this);
        hidden = Prefs.hidden(this);
        showSystem = Prefs.showSystem(this);
        filters = Prefs.filters(this);
        activeFilter = Prefs.activeFilter(this);
        lv = findViewById(R.id.lvApps);
        tvCount = findViewById(R.id.tvCount);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnFilter).setOnClickListener(v -> showFilterDialog());
        findViewById(R.id.btnSort).setOnClickListener(v -> showSortDialog(this::applySortNow));
        EditText et = findViewById(R.id.etSearch);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b1, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b1, int c) {}
            @Override public void afterTextChanged(Editable s) { query = s.toString().trim().toLowerCase(); refreshList(); }
        });
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : ris) {
                ApplicationInfo ai = ri.activityInfo == null ? null : ri.activityInfo.applicationInfo;
                if (ai == null || seen.contains(ai.packageName)) continue;
                seen.add(ai.packageName);
                AppItem it = new AppItem();
                it.pkg = ai.packageName;
                it.label = String.valueOf(ai.loadLabel(pm));
                it.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                try { android.content.pm.PackageInfo pi = pm.getPackageInfo(ai.packageName, 0); it.installTime = pi.firstInstallTime; it.updateTime = pi.lastUpdateTime; } catch (Exception ignored) {}
                all.add(it);
            }
            Collections.sort(all, (a, c) -> a.label.compareToIgnoreCase(c.label));
            if ("recent".equals(Prefs.sortMode(AppSelectActivity.this))) loadRecent();
            for (AppItem it : all) {
                Long lu = recent.get(it.pkg);
                it.lastUsed = lu == null ? 0L : lu;
                try { icons.put(it.pkg, pm.getApplicationIcon(it.pkg)); } catch (Exception ignored) {}
            }
            runOnUiThread(() -> {
                adapter = new AppAdapter();
                lv.setAdapter(adapter);
                refreshList();
            });
        }).start();
    }

    private void loadRecent() {
        try {
            Shell.su("appops set " + getPackageName() + " GET_USAGE_STATS allow");
            UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            List<UsageStats> list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 30L * 24 * 3600 * 1000, now);
            if (list != null) {
                for (UsageStats u : list) {
                    long t = Math.max(u.getLastTimeUsed(), u.getLastTimeStamp());
                    Long old = recent.get(u.getPackageName());
                    if (old == null || t > old) recent.put(u.getPackageName(), t);
                }
            }
            for (AppItem it : all) {
                Long lu = recent.get(it.pkg);
                it.lastUsed = lu == null ? 0L : lu;
            }
        } catch (Exception ignored) {}
    }

    private Comparator<AppItem> comparator() {
        String mode = Prefs.sortMode(this);
        if ("name_desc".equals(mode)) return (a, b) -> b.label.compareToIgnoreCase(a.label);
        if ("install_new".equals(mode)) return (a, b) -> Long.compare(b.installTime, a.installTime);
        if ("install_old".equals(mode)) return (a, b) -> Long.compare(a.installTime, b.installTime);
        if ("update_new".equals(mode)) return (a, b) -> Long.compare(b.updateTime, a.updateTime);
        if ("recent".equals(mode)) return (a, b) -> Long.compare(b.lastUsed, a.lastUsed);
        return (a, b) -> a.label.compareToIgnoreCase(b.label);
    }

    private void sortVisible() {
        Collections.sort(visible, comparator());
    }

    private void applySortNow() {
        if ("recent".equals(Prefs.sortMode(this))) {
            new Thread(() -> {
                loadRecent();
                runOnUiThread(() -> { sortVisible(); if (adapter != null) adapter.notifyDataSetChanged(); });
            }).start();
        } else {
            sortVisible();
            if (adapter != null) adapter.notifyDataSetChanged();
        }
    }

    private void showSortDialog(final Runnable onDone) {
        final Dialog d = Ui.dialog(this, getString(R.string.sort_title), null, null);
        LinearLayout body = Ui.body(d);
        final String[] keys = {"name_asc", "name_desc", "install_new", "install_old", "update_new", "recent"};
        final int[] names = {R.string.sort_name_asc, R.string.sort_name_desc, R.string.sort_install_new, R.string.sort_install_old, R.string.sort_update_new, R.string.sort_recent};
        final String cur = Prefs.sortMode(this);
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            body.addView(Ui.rowSel(this, getString(names[i]), null, k.equals(cur), null, v -> {
                Prefs.setSortMode(this, k);
                d.dismiss();
                if (onDone != null) onDone.run();
            }));
        }
        Ui.button(d, getString(R.string.close), false, v -> d.dismiss());
        d.show();
    }

    private Set<String> activeFilterApps() {
        if (activeFilter == null || activeFilter.isEmpty()) return null;
        for (int i = 0; i < filters.length(); i++) {
            JSONObject o = filters.optJSONObject(i);
            if (o != null && activeFilter.equals(o.optString("id"))) {
                JSONArray a = o.optJSONArray("apps");
                Set<String> s = new HashSet<>();
                if (a != null) for (int j = 0; j < a.length(); j++) s.add(a.optString(j));
                return s;
            }
        }
        return null;
    }

    private void refreshList() {
        visible.clear();
        Set<String> fa = activeFilterApps();
        for (AppItem it : all) {
            if (!showSystem && it.system) continue;
            if (hidden.contains(it.pkg)) continue;
            if (fa != null && !fa.contains(it.pkg)) continue;
            if (!query.isEmpty() && !it.label.toLowerCase().contains(query) && !it.pkg.toLowerCase().contains(query)) continue;
            visible.add(it);
        }
        sortVisible();
        if (adapter != null) adapter.notifyDataSetChanged();
        updateCount();
    }

    private void updateCount() {
        tvCount.setText(getString(R.string.selected_fmt, selected.size(), visible.size(), all.size()));
    }

    private void toggle(AppItem it) {
        if (selected.contains(it.pkg)) selected.remove(it.pkg); else selected.add(it.pkg);
        Prefs.setSelected(this, selected);
        if (adapter != null) adapter.notifyDataSetChanged();
        updateCount();
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int i) { return visible.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int pos, View cv, ViewGroup parent) {
            if (cv == null) cv = LayoutInflater.from(AppSelectActivity.this).inflate(R.layout.item_app, parent, false);
            cv.setTag("boost15");
            final AppItem it = visible.get(pos);
            ImageView iv = cv.findViewById(R.id.ivIcon);
            TextView tvName = cv.findViewById(R.id.tvName);
            TextView tvPkg = cv.findViewById(R.id.tvPkg);
            CheckBox cb = cv.findViewById(R.id.cb);
            tvName.setText(it.label);
            tvPkg.setText(getString(R.string.pkg_fmt, it.pkg, getString(it.system ? R.string.tag_system : R.string.tag_user)));
            cb.setChecked(selected.contains(it.pkg));
            Drawable d = icons.get(it.pkg);
            if (d != null) iv.setImageDrawable(d); else iv.setImageResource(android.R.drawable.sym_def_app_icon);
            cv.setOnClickListener(v -> toggle(it));
            return cv;
        }
    }

    private String[] labelsOf(List<AppItem> list) {
        String[] a = new String[list.size()];
        for (int i = 0; i < list.size(); i++) a[i] = list.get(i).label + "（" + getString(list.get(i).system ? R.string.tag_system : R.string.tag_user) + "）";
        return a;
    }

    private void showFilterDialog() {
        final Dialog dlg = Ui.dialog(this, getString(R.string.filter), null, null);
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_filter, null);
        Ui.body(dlg).addView(v);
        final Switch sw = v.findViewById(R.id.swSystem);
        sw.setChecked(showSystem);
        sw.setOnCheckedChangeListener((btn, val) -> { showSystem = val; Prefs.setShowSystem(this, val); refreshList(); });
        final LinearLayout ll = v.findViewById(R.id.llFilters);
        final TextView tvHidden = v.findViewById(R.id.tvManageHidden);
        rebuildFilters(ll);
        tvHidden.setText(getString(R.string.filter_hidden, hidden.size()));
        tvHidden.setOnClickListener(x -> showHiddenDialog(tvHidden));
        v.findViewById(R.id.btnNewFilter).setOnClickListener(x -> showNewFilterDialog(ll));
        v.findViewById(R.id.btnReset).setOnClickListener(x -> {
            showSystem = false; hidden.clear(); filters = new JSONArray(); activeFilter = "";
            Prefs.setShowSystem(this, false); Prefs.setHidden(this, hidden); Prefs.setFilters(this, filters); Prefs.setActiveFilter(this, "");
            sw.setChecked(false); refreshList(); rebuildFilters(ll);
            tvHidden.setText(getString(R.string.filter_hidden, 0));
        });
        v.findViewById(R.id.btnDone).setOnClickListener(x -> dlg.dismiss());
        dlg.show();
    }

    private void rebuildFilters(final LinearLayout ll) {
        ll.removeAllViews();
        ll.addView(makeChip(getString(R.string.filter_all), activeFilter.isEmpty(), v -> { activeFilter = ""; Prefs.setActiveFilter(this, ""); refreshList(); rebuildFilters(ll); }, null));
        for (int i = 0; i < filters.length(); i++) {
            final JSONObject o = filters.optJSONObject(i);
            if (o == null) continue;
            final String id = o.optString("id");
            final String name = o.optString("name");
            JSONArray a = o.optJSONArray("apps");
            int n = a == null ? 0 : a.length();
            ll.addView(makeChip(name + " (" + n + ")", id.equals(activeFilter), v -> {
                activeFilter = id.equals(activeFilter) ? "" : id;
                Prefs.setActiveFilter(this, activeFilter);
                refreshList(); rebuildFilters(ll);
            }, v -> { showFilterOptions(o, ll); return true; }));
        }
    }

    private TextView makeChip(String text, boolean on, View.OnClickListener click, View.OnLongClickListener lc) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        int padH = Ui.dp(this, 12), padV = Ui.dp(this, 6);
        t.setPadding(padH, padV, padH, padV);
        t.setBackgroundResource(on ? R.drawable.bg_chip_sel : R.drawable.bg_chip);
        t.setTextColor(getColor(on ? R.color.accent2 : R.color.text_primary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 6);
        t.setLayoutParams(lp);
        t.setOnClickListener(click);
        if (lc != null) t.setOnLongClickListener(lc);
        return t;
    }

    private void showFilterOptions(final JSONObject o, final LinearLayout ll) {
        final Dialog d = Ui.dialog(this, o.optString("name"), null, null);
        LinearLayout body = Ui.body(d);
        body.addView(Ui.row(this, getString(R.string.opt_rename), null, null, true, null, v -> { d.dismiss(); renameFilter(o, ll); }));
        body.addView(Ui.row(this, getString(R.string.opt_delete), null, null, true, null, v -> {
            d.dismiss();
            JSONArray na = new JSONArray();
            for (int i = 0; i < filters.length(); i++) {
                JSONObject x = filters.optJSONObject(i);
                if (x != null && !o.optString("id").equals(x.optString("id"))) na.put(x);
            }
            filters = na;
            Prefs.setFilters(this, filters);
            if (o.optString("id").equals(activeFilter)) { activeFilter = ""; Prefs.setActiveFilter(this, ""); }
            refreshList(); rebuildFilters(ll);
        }));
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        d.show();
    }

    private void renameFilter(final JSONObject o, final LinearLayout ll) {
        final Dialog d = Ui.dialog(this, getString(R.string.rename_title), null, null);
        final EditText et = new EditText(this);
        et.setText(o.optString("name"));
        et.setTextColor(getColor(R.color.text_primary));
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        Ui.body(d).addView(et);
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        Ui.button(d, getString(R.string.ok), true, v -> {
            try { o.put("name", et.getText().toString().trim()); } catch (Exception ignored) {}
            Prefs.setFilters(this, filters); rebuildFilters(ll); d.dismiss();
        });
        d.show();
    }

    private void showNewFilterDialog(final LinearLayout ll) {
        final Dialog d = Ui.dialog(this, getString(R.string.new_filter_title), null, null);
        final EditText et = new EditText(this);
        et.setHint(R.string.new_filter_hint);
        et.setTextColor(getColor(R.color.text_primary));
        et.setHintTextColor(getColor(R.color.input_hint));
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        Ui.body(d).addView(et);
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        Ui.button(d, getString(R.string.next), true, v -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) name = "Filter " + (filters.length() + 1);
            d.dismiss();
            showPickAppsDialog(name, ll);
        });
        d.show();
    }

    private void showPickAppsDialog(final String name, final LinearLayout ll) {
        final List<AppItem> list = new ArrayList<>(all);
        final boolean[] checked = new boolean[list.size()];
        showMultiDialog(getString(R.string.pick_apps, name), list, checked, v -> {
            JSONArray apps = new JSONArray();
            for (int i = 0; i < list.size(); i++) if (checked[i]) apps.put(list.get(i).pkg);
            try {
                JSONObject o = new JSONObject();
                o.put("id", "f" + System.currentTimeMillis());
                o.put("name", name);
                o.put("apps", apps);
                filters.put(o);
                Prefs.setFilters(this, filters);
                activeFilter = o.getString("id");
                Prefs.setActiveFilter(this, activeFilter);
            } catch (Exception ignored) {}
            refreshList(); rebuildFilters(ll);
        });
    }

    private void showHiddenDialog(final TextView tvHidden) {
        final List<AppItem> list = new ArrayList<>(all);
        final boolean[] checked = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) checked[i] = hidden.contains(list.get(i).pkg);
        showMultiDialog(getString(R.string.hidden_title), list, checked, v -> {
            hidden.clear();
            for (int i = 0; i < list.size(); i++) if (checked[i]) hidden.add(list.get(i).pkg);
            Prefs.setHidden(this, hidden);
            refreshList();
            tvHidden.setText(getString(R.string.filter_hidden, hidden.size()));
        });
    }

    private void showMultiDialog(final String title, final List<AppItem> list, final boolean[] checked, final View.OnClickListener onSave) {
        if ("recent".equals(Prefs.sortMode(this))) loadRecent();
        final List<AppItem> disp = new ArrayList<>(list);
        Collections.sort(disp, comparator());
        final Dialog d = Ui.dialog(this, title, getString(R.string.sort_btn), null);
        d.findViewById(R.id.dlgAction).setOnClickListener(v -> {
            d.dismiss();
            showSortDialog(() -> showMultiDialog(title, list, checked, onSave));
        });
        ListView lv2 = new ListView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 360));
        lv2.setLayoutParams(lp);
        final String[] labels = labelsOf(disp);
        lv2.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return disp.size(); }
            @Override public Object getItem(int i) { return disp.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(final int pos, View cv, ViewGroup parent) {
                LinearLayout row = new LinearLayout(AppSelectActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setTag("boost15");
                row.setPadding(Ui.dp(AppSelectActivity.this, 4), Ui.dp(AppSelectActivity.this, 8), Ui.dp(AppSelectActivity.this, 4), Ui.dp(AppSelectActivity.this, 8));
                final int origIdx = list.indexOf(disp.get(pos));
                CheckBox cb = new CheckBox(AppSelectActivity.this);
                cb.setChecked(checked[origIdx]);
                cb.setClickable(false);
                cb.setFocusable(false);
                ImageView iv = new ImageView(AppSelectActivity.this);
                int sz = Ui.dp(AppSelectActivity.this, 34);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(sz, sz);
                ilp.leftMargin = Ui.dp(AppSelectActivity.this, 8);
                ilp.rightMargin = Ui.dp(AppSelectActivity.this, 10);
                iv.setLayoutParams(ilp);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Drawable d = icons.get(disp.get(pos).pkg);
                if (d != null) iv.setImageDrawable(d); else iv.setImageResource(android.R.drawable.sym_def_app_icon);
                TextView tv = new TextView(AppSelectActivity.this);
                tv.setText(labels[pos]);
                tv.setTextSize(13);
                tv.setTextColor(getColor(R.color.text_primary));
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(cb);
                row.addView(iv);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.setOnClickListener(v -> { checked[origIdx] = !checked[origIdx]; cb.setChecked(checked[origIdx]); });
                return row;
            }
        });
        Ui.body(d).addView(lv2);
        Ui.button(d, getString(R.string.cancel), false, v -> d.dismiss());
        Ui.button(d, getString(R.string.save), true, v -> { onSave.onClick(v); d.dismiss(); });
        d.show();
    }
}
