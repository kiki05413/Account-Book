package com.example.localledger;

import android.content.Context;
import android.content.SharedPreferences;

final class MonitoringState {
    private static final String PREFERENCES = "notification_monitor";

    private MonitoringState() {}

    static void setConnected(Context context, boolean connected, long connectedAt) {
        SharedPreferences.Editor editor = preferences(context).edit().putBoolean("connected", connected);
        if (connected) editor.putLong("connected_at", connectedAt);
        editor.apply();
    }

    static boolean isConnected(Context context) {
        return preferences(context).getBoolean("connected", false);
    }

    static void recordSms(Context context, long receivedAt) {
        preferences(context).edit().putLong("sms_last_seen", receivedAt).apply();
    }

    static void recordNotificationCallback(Context context, long receivedAt) {
        preferences(context).edit().putLong("notification_callback_last_seen", receivedAt).apply();
    }

    static void recordOctopus(Context context, long receivedAt) {
        preferences(context).edit().putLong("octopus_last_seen", receivedAt).apply();
    }

    static long lastSms(Context context) {
        return preferences(context).getLong("sms_last_seen", 0);
    }

    static long lastNotificationCallback(Context context) {
        return preferences(context).getLong("notification_callback_last_seen", 0);
    }

    static long lastOctopus(Context context) {
        return preferences(context).getLong("octopus_last_seen", 0);
    }

    static long lastConnected(Context context) {
        return preferences(context).getLong("connected_at", 0);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
