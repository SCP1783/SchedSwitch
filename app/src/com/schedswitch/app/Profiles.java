package com.schedswitch.app;

import android.content.Context;

public final class Profiles {
    /** A 档：性能微调（80%~90% 动态上限，下限最低）。 */
    public static final String A = "performance";
    /** B 档：均衡日常（65%~80% 动态上限，下限最低）。 */
    public static final String B = "balance";
    /** C 档：狂暴游戏（85%~100% 动态上限，下限 ~45%）。 */
    public static final String C = "berserk";
    /** D 档：省电待机（40%~50% 动态上限，下限最低）。 */
    public static final String D = "power";
    public static final String[] KEYS = {A, B, C, D};

    public static boolean valid(String k) {
        return A.equals(k) || B.equals(k) || C.equals(k) || D.equals(k);
    }
    public static int titleRes(String k) {
        if (A.equals(k)) return R.string.tile_a;
        if (C.equals(k)) return R.string.tile_c;
        if (D.equals(k)) return R.string.tile_d;
        return R.string.tile_b;
    }
    public static int shortRes(String k) {
        if (A.equals(k)) return R.string.w_a;
        if (C.equals(k)) return R.string.w_c;
        if (D.equals(k)) return R.string.w_d;
        return R.string.w_b;
    }
    public static String title(Context c, String k) {
        return c.getString(titleRes(k));
    }
    public static String shortName(Context c, String k) {
        return c.getString(shortRes(k));
    }
    public static String maxGhz(String k) {
        if (A.equals(k)) return "3.03";
        if (C.equals(k)) return "3.03";
        if (D.equals(k)) return "1.40";
        return "2.02";
    }
}
