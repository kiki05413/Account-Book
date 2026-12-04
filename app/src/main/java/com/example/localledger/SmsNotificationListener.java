package com.example.localledger;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.os.Parcelable;
import android.provider.Telephony;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SmsNotificationListener extends NotificationListenerService {
    private LedgerDatabase database;

    @Override
    public void onCreate() {
        super.onCreate();
        database = new LedgerDatabase(this);
        LedgerNotifications.ensureChannel(this);
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        MonitoringState.setConnected(this, true, System.currentTimeMillis());
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        MonitoringState.setConnected(this, false, 0);
        requestRebind(new android.content.ComponentName(this, SmsNotificationListener.class));
    }

    @Override
    public void onNotificationPosted(StatusBarNotification statusBarNotification) {
        long receivedAt = statusBarNotification.getPostTime();
        MonitoringState.recordNotificationCallback(this, receivedAt);

        String smsPackage = Telephony.Sms.getDefaultSmsPackage(this);
        String packageName = statusBarNotification.getPackageName();
        boolean smsNotification = smsPackage != null && smsPackage.equals(packageName);
        boolean octopusNotification = !smsNotification && isOctopusPackage(packageName);
        if (!smsNotification && !octopusNotification) return;

        if (smsNotification) MonitoringState.recordSms(this, receivedAt);
        else MonitoringState.recordOctopus(this, receivedAt);

        String message = notificationText(statusBarNotification.getNotification());
        if (message.isEmpty()) return;
        if (smsNotification) {
            if (!BankSmsParser.looksLikeFinancialNotification(message) || isRefundOrReversal(message)) return;
            recordOrPend(message, BankSmsParser.sourceName(message), receivedAt, false);
            return;
        }
        if (message.isEmpty() || !BankSmsParser.looksLikeOctopusEvent(message)
                || isRefundOrReversal(message)) return;
        recordOrPend(message, "八達通", receivedAt, true);
    }

    private void recordOrPend(String message, String source, long receivedAt, boolean octopus) {
        BankSmsParser.ParsedTransaction parsed = octopus
                ? BankSmsParser.parseOctopus(message, receivedAt)
                : BankSmsParser.parse(message, receivedAt);
        if (parsed == null) {
            database.addPending(source, BankSmsParser.sanitize(message), receivedAt);
            return;
        }
        if (database.addParsed(parsed, message)) {
            LedgerNotifications.showSaved(this, source, parsed.currency, parsed.amountMinor, parsed.merchant);
        }
    }

    private boolean isOctopusPackage(String packageName) {
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(packageName, 0);
            CharSequence label = getPackageManager().getApplicationLabel(info);
            String appLabel = label == null ? "" : label.toString().toLowerCase(Locale.ROOT);
            String identifier = packageName.toLowerCase(Locale.ROOT);
            return appLabel.contains("八達通") || appLabel.contains("八达通")
                    || appLabel.contains("octopus") || identifier.contains("octopus");
        } catch (PackageManager.NameNotFoundException exception) {
            return packageName.toLowerCase(Locale.ROOT).contains("octopus");
        }
    }

    @Override
    public void onDestroy() {
        MonitoringState.setConnected(this, false, 0);
        if (database != null) database.close();
        super.onDestroy();
    }

    private String notificationText(Notification notification) {
        Bundle extras = notification.extras;
        if (extras == null) return "";

        List<String> parts = new ArrayList<>();
        append(parts, extras.getCharSequence(Notification.EXTRA_TITLE));
        append(parts, extras.getCharSequence(Notification.EXTRA_TEXT));
        append(parts, extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null) {
            for (CharSequence line : lines) append(parts, line);
        }
        Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (messages != null) {
            for (Parcelable message : messages) {
                if (message instanceof Bundle) append(parts, ((Bundle) message).getCharSequence("text"));
            }
        }
        return String.join(" ", parts).trim();
    }

    private void append(List<String> parts, CharSequence value) {
        if (value == null) return;
        String text = value.toString().trim();
        if (!text.isEmpty() && !parts.contains(text)) parts.add(text);
    }

    private boolean isRefundOrReversal(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("退款") || lower.contains("撤销") || lower.contains("撤銷")
                || lower.contains("退貨") || lower.contains("退货")
                || lower.contains("冲正") || lower.contains("沖正")
                || lower.contains("refund") || lower.contains("reversal")
                || lower.contains("cancelled");
    }

}
