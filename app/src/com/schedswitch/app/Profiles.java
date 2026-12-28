package com.schedswitch.app;

public final class Profiles {
    public static final String A = "conservative";
    public static final String B = "balance";
    public static final String C = "performance";
    public static final String D = "power";
    public static final String[] KEYS = {A, B, C, D};

    public static boolean valid(String k) {
        return A.equals(k) || B.equals(k) || C.equals(k) || D.equals(k);
    }
    public static String title(String k) {
        if (A.equals(k)) return "A 保守微调";
        if (C.equals(k)) return "C 性能游戏";
        if (D.equals(k)) return "D 省电待机";
        return "B 均衡日常";
    }
    public static String shortName(String k) {
        if (A.equals(k)) return "A 保守";
        if (C.equals(k)) return "C 性能";
        if (D.equals(k)) return "D 省电";
        return "B 均衡";
    }
    public static String maxGhz(String k) {
        if (A.equals(k)) return "3.03";
        if (C.equals(k)) return "3.03";
        if (D.equals(k)) return "1.40";
        return "2.02";
    }
}
