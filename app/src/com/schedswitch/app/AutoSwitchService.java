package com.schedswitch.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import java.util.Set;

public class AutoSwitchService extends AccessibilityService {
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean appActive = false;
    private String lastPkg = "";
    private final Runnable revert = new Runnable() {
        @Override public void run() {
            if (!Prefs.autoMode(AutoSwitchService.this)) return;
            if (Prefs.selected(AutoSwitchService.this).contains(lastPkg)) return;
            new Thread(() -> {
                if (Shell.switchProfile(Profiles.B)) {
                    Prefs.setProfile(AutoSwitchService.this, Profiles.B);
                    Prefs.clearTimer(AutoSwitchService.this);
                }
                h.post(() -> {
                    appActive = false;
                    WidgetRenderer.refreshAll(AutoSwitchService.this);
                    SchedulerService.ensure(AutoSwitchService.this);
                });
            }).start();
        }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = e.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        if (pkg.equals(getPackageName()) || "com.android.systemui".equals(pkg)) return;
        if (!Prefs.autoMode(this)) return;
        Set<String> sel = Prefs.selected(this);
        if (sel.contains(pkg)) {
            lastPkg = pkg;
            h.removeCallbacks(revert);
            if (!appActive) {
                appActive = true;
                new Thread(() -> {
                    if (Shell.switchProfile(Profiles.C)) {
                        Prefs.setProfile(AutoSwitchService.this, Profiles.C);
                        Prefs.clearTimer(AutoSwitchService.this);
                    }
                    h.post(() -> {
                        WidgetRenderer.refreshAll(AutoSwitchService.this);
                        SchedulerService.ensure(AutoSwitchService.this);
                    });
                }).start();
            }
        } else if (appActive) {
            lastPkg = pkg;
            h.removeCallbacks(revert);
            h.postDelayed(revert, 5000);
        }
    }

    @Override public void onInterrupt() {}
    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.notificationTimeout = 100;
            setServiceInfo(info);
        }
    }
}
