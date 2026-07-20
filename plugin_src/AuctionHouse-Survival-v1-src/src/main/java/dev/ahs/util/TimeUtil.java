package dev.ahs.util;

public final class TimeUtil {
    private TimeUtil() {}

    public static String formatRemaining(long millis) {
        if (millis <= 0) return "0s";
        long s = millis / 1000;
        long m = s / 60;
        long h = m / 60;
        long d = h / 24;
        if (d > 0) return d + "d " + (h % 24) + "h";
        if (h > 0) return h + "h " + (m % 60) + "m";
        if (m > 0) return m + "m " + (s % 60) + "s";
        return s + "s";
    }
}
