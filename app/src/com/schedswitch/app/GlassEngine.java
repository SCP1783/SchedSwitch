package com.schedswitch.app;

import android.content.Context;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * 液态玻璃能力探测：
 * - 真实背景模糊：Android 12+ 且 SurfaceFlinger 支持背景模糊，并且系统允许跨窗口模糊时，
 *   直接在窗口上启用 FLAG_BLUR_BEHIND + setBackgroundBlurRadius，由系统做真实模糊；
 * - 真实折射：Android 13+ 提供 AGSL RuntimeShader（保留能力标记，供后续接入真实折射着色器）；
 * - 其余设备（含本机 oxygen / Android 10 / MIUI 12）自动回退到 Canvas 模拟液态玻璃。
 */
public final class GlassEngine {
    private static int sBlur = -1;      // -1 未探测, 0 不可用, 1 可用
    private static int sRefract = -1;

    private GlassEngine() {}

    public static boolean realBlurAvailable(Context c) {
        if (sBlur != -1) return sBlur == 1;
        boolean ok = false;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                ok = "1".equals(prop("ro.surface_flinger.supports_background_blur"));
                if (ok && c != null) {
                    WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
                    if (wm != null) {
                        Method m = wm.getClass().getMethod("isCrossWindowBlurEnabled");
                        Object r = m.invoke(wm);
                        ok = (r instanceof Boolean) && (Boolean) r;
                    }
                }
            }
        } catch (Throwable ignored) { ok = false; }
        sBlur = ok ? 1 : 0;
        return ok;
    }

    public static boolean realRefractionAvailable() {
        if (sRefract != -1) return sRefract == 1;
        boolean ok = false;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                Class.forName("android.graphics.RuntimeShader");
                ok = true;
            }
        } catch (Throwable ignored) { ok = false; }
        sRefract = ok ? 1 : 0;
        return ok;
    }

    /** 在当前窗口上启用系统真实背景模糊；失败返回 false。 */
    public static boolean applyWindowBlur(Window w, int radiusPx) {
        if (w == null) return false;
        try {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            w.setAttributes(lp);
            Method m = Window.class.getMethod("setBackgroundBlurRadius", int.class);
            m.invoke(w, radiusPx);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String prop(String key) {
        String v = "";
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
            v = br.readLine();
            br.close();
            p.waitFor();
        } catch (Throwable ignored) {}
        return v == null ? "" : v.trim();
    }
}
