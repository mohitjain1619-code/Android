package com.mohit.camverz;

import android.content.Context;
import android.content.SharedPreferences;

public class CallLimitManager {
    private static final String PREF_NAME = "camverz_call_limits";
    private static final String KEY_FREE_SECONDS_LEFT = "free_seconds_left";
    private static final String KEY_REWARDED_ADS_WATCHED = "rewarded_ads_watched";
    private static final String KEY_REWARDED_TIER = "rewarded_tier";
    private static final String KEY_LIMIT_BLOCKED_TIME = "limit_blocked_time";
    private static final String KEY_BLOCK_LEVEL = "block_level";
    private static final String KEY_DISCONNECTED_DUE_TO_LIMIT = "disconnected_due_to_limit";

    public static void setDisconnectedDueToLimit(Context context, boolean value) {
        if (context == null) return;
        getPrefs(context).edit().putBoolean(KEY_DISCONNECTED_DUE_TO_LIMIT, value).commit();
    }

    public static boolean isDisconnectedDueToLimit(Context context) {
        if (context == null) return false;
        return getPrefs(context).getBoolean(KEY_DISCONNECTED_DUE_TO_LIMIT, false);
    }

    private static final long INITIAL_FREE_SECONDS = 300; // 5 minutes

    public static SharedPreferences getPrefs(Context context) {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static long getFreeSecondsLeft(Context context) {
        return getPrefs(context).getLong(KEY_FREE_SECONDS_LEFT, INITIAL_FREE_SECONDS);
    }

    public static void decrementFreeSeconds(Context context) {
        long seconds = getFreeSecondsLeft(context);
        if (seconds > 0) {
            getPrefs(context).edit().putLong(KEY_FREE_SECONDS_LEFT, seconds - 1).apply();
        }
    }

    public static void addFreeSeconds(Context context, long seconds) {
        if (context == null || seconds <= 0) return;
        long current = Math.max(0L, getFreeSecondsLeft(context));
        getPrefs(context).edit()
                .putLong(KEY_FREE_SECONDS_LEFT, current + seconds)
                .putBoolean(KEY_DISCONNECTED_DUE_TO_LIMIT, false)
                .commit();
    }

    public static int getRewardedAdsWatched(Context context) {
        return getPrefs(context).getInt(KEY_REWARDED_ADS_WATCHED, 0);
    }

    public static void incrementRewardedAdsWatched(Context context) {
        int watched = getRewardedAdsWatched(context);
        getPrefs(context).edit().putInt(KEY_REWARDED_ADS_WATCHED, watched + 1).commit();
    }

    public static void resetRewardedAdsWatched(Context context) {
        getPrefs(context).edit().putInt(KEY_REWARDED_ADS_WATCHED, 0).commit();
    }

    public static int getRewardedTier(Context context) {
        return getPrefs(context).getInt(KEY_REWARDED_TIER, 1);
    }

    public static void setRewardedTier(Context context, int tier) {
        getPrefs(context).edit().putInt(KEY_REWARDED_TIER, tier).commit();
    }

    public static int getBlockLevel(Context context) {
        return getPrefs(context).getInt(KEY_BLOCK_LEVEL, 1);
    }

    public static void setBlockLevel(Context context, int level) {
        getPrefs(context).edit().putInt(KEY_BLOCK_LEVEL, level).apply();
    }

    public static long getLimitBlockedTime(Context context) {
        return getPrefs(context).getLong(KEY_LIMIT_BLOCKED_TIME, 0);
    }

    public static void setLimitBlockedTime(Context context, long timestamp) {
        getPrefs(context).edit().putLong(KEY_LIMIT_BLOCKED_TIME, timestamp).apply();
    }

    public static long getBlockDurationMs(Context context) {
        int level = getBlockLevel(context);
        switch (level) {
            case 1:
                return 30L * 60L * 1000L; // 30 minutes
            case 2:
                return 8L * 60L * 60L * 1000L; // 8 hours
            case 3:
            default:
                return 12L * 60L * 60L * 1000L; // 12 hours
        }
    }

    public static boolean isBlocked(Context context) {
        long blockedTime = getLimitBlockedTime(context);
        if (blockedTime == 0) return false;

        long elapsed = System.currentTimeMillis() - blockedTime;
        long duration = getBlockDurationMs(context);
        if (elapsed >= duration) {
            // Cooldown duration passed! Advance block level for next round and reset session to 15 min cycle
            int currentLevel = getBlockLevel(context);
            int nextLevel = (currentLevel >= 3) ? 1 : (currentLevel + 1);
            resetLimitsForNextSession(context, nextLevel);
            return false;
        }
        return true;
    }

    public static long getRemainingBlockTimeMs(Context context) {
        long blockedTime = getLimitBlockedTime(context);
        if (blockedTime == 0) return 0;
        long elapsed = System.currentTimeMillis() - blockedTime;
        long duration = getBlockDurationMs(context);
        return Math.max(0, duration - elapsed);
    }

    public static String getFormattedRemainingBlockTime(Context context) {
        long ms = getRemainingBlockTimeMs(context);
        long totalSec = ms / 1000;
        long hours = totalSec / 3600;
        long minutes = (totalSec % 3600) / 60;
        long seconds = totalSec % 60;

        if (hours > 0) {
            return String.format(java.util.Locale.US, "%d hour(s) %d minute(s)", hours, minutes);
        } else if (minutes > 0) {
            return String.format(java.util.Locale.US, "%d minute(s) %d second(s)", minutes, seconds);
        } else {
            return String.format(java.util.Locale.US, "%d second(s)", seconds);
        }
    }

    public static void resetLimitsForNextSession(Context context, int nextBlockLevel) {
        if (context == null) return;
        getPrefs(context).edit()
                .putLong(KEY_FREE_SECONDS_LEFT, INITIAL_FREE_SECONDS)
                .putInt(KEY_REWARDED_ADS_WATCHED, 0)
                .putInt(KEY_REWARDED_TIER, 1)
                .putInt(KEY_BLOCK_LEVEL, nextBlockLevel)
                .putLong(KEY_LIMIT_BLOCKED_TIME, 0)
                .apply();
    }

    public static void resetLimits(Context context) {
        resetLimitsForNextSession(context, 1);
    }
}
