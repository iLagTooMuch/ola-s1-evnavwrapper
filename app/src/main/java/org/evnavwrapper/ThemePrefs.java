package org.evnavwrapper;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Calendar;
import java.util.Locale;

final class ThemePrefs {
    static final int MODE_LIGHT = 0;
    static final int MODE_DARK = 1;
    static final int MODE_AUTO = 2;

    // Default: light by day, dark by night.
    static final int DEFAULT_MODE = MODE_AUTO;
    static final int DEFAULT_LIGHT_MIN = 6 * 60;  // 06:00
    static final int DEFAULT_DARK_MIN = 18 * 60;  // 18:00

    private static final String PREFS_NAME = "ev_nav_wrapper_prefs";
    private static final String KEY_MODE = "theme_mode";
    private static final String KEY_LIGHT_MIN = "auto_light_minutes";
    private static final String KEY_DARK_MIN = "auto_dark_minutes";

    private ThemePrefs() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static int getMode(Context context) {
        int mode = prefs(context).getInt(KEY_MODE, DEFAULT_MODE);
        if (mode < MODE_LIGHT || mode > MODE_AUTO) {
            return DEFAULT_MODE;
        }
        return mode;
    }

    static void setMode(Context context, int mode) {
        prefs(context).edit().putInt(KEY_MODE, mode).apply();
    }

    static int getLightStartMinutes(Context context) {
        return clampMinutes(prefs(context).getInt(KEY_LIGHT_MIN, DEFAULT_LIGHT_MIN));
    }

    static int getDarkStartMinutes(Context context) {
        return clampMinutes(prefs(context).getInt(KEY_DARK_MIN, DEFAULT_DARK_MIN));
    }

    static void setLightStartMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_LIGHT_MIN, clampMinutes(minutes)).apply();
    }

    static void setDarkStartMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_DARK_MIN, clampMinutes(minutes)).apply();
    }

    static int clampMinutes(int totalMinutes) {
        int mod = totalMinutes % (24 * 60);
        return mod < 0 ? mod + (24 * 60) : mod;
    }

    static boolean resolveIsDark(Context context) {
        int mode = getMode(context);
        if (mode == MODE_LIGHT) {
            return false;
        }
        if (mode == MODE_DARK) {
            return true;
        }
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int lightMin = getLightStartMinutes(context);
        int darkMin = getDarkStartMinutes(context);
        if (lightMin < darkMin) {
            return !(nowMin >= lightMin && nowMin < darkMin);
        } else if (lightMin > darkMin) {
            return nowMin >= darkMin && nowMin < lightMin;
        }
        return true;
    }

    static long millisUntilNextTransition(Context context) {
        if (getMode(context) != MODE_AUTO) {
            return -1L;
        }
        int lightMin = getLightStartMinutes(context);
        int darkMin = getDarkStartMinutes(context);
        if (lightMin == darkMin) {
            return -1L;
        }
        long nowMs = System.currentTimeMillis();
        long nextLight = nextOccurrenceMillis(nowMs, lightMin);
        long nextDark = nextOccurrenceMillis(nowMs, darkMin);
        long next = Math.min(nextLight, nextDark);
        long delay = next - nowMs;
        return delay > 0L ? delay : 60_000L;
    }

    private static long nextOccurrenceMillis(long nowMs, int targetMinutes) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        cal.set(Calendar.HOUR_OF_DAY, targetMinutes / 60);
        cal.set(Calendar.MINUTE, targetMinutes % 60);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 500);
        if (cal.getTimeInMillis() <= nowMs) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    static String formatMinutes(int totalMinutes) {
        int clamped = clampMinutes(totalMinutes);
        return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60);
    }
}
