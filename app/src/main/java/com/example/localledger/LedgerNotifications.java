package com.example.localledger;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

final class LedgerNotifications {
    private static final String CHANNEL_ID = "recorded_transactions";
    private static final DecimalFormat MONEY =
            new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));

    private LedgerNotifications() {}

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "記帳成功通知", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("新增交易記錄後顯示確認通知");
            manager.createNotificationChannel(channel);
        }
    }

    static void showSaved(Context context, String source, String currency, long amountMinor,
                          String merchant) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;

        ensureChannel(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        String details = merchant + " · " + currency + " " + MONEY.format(amountMinor / 100.0)
                + " · " + source;
        Intent openHome = new Intent(context, MainActivity.class)
                .setAction(MainActivity.ACTION_OPEN_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(context, 0, openHome,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ledger)
                .setContentTitle("已新增記帳")
                .setContentText(details)
                .setStyle(new Notification.BigTextStyle().bigText(details))
                .setContentIntent(contentIntent)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(new Notification.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_ledger)
                        .setContentTitle("本地記帳")
                        .setContentText("已新增一筆記錄")
                        .build())
                .setAutoCancel(true)
                .build();
        manager.notify((int) (System.nanoTime() & 0x7fffffff), notification);
    }
}
