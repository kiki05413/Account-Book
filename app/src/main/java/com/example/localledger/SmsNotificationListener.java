package com.example.localledger;

import android.app.Notification;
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
    }

    @Override
    public void onNotificationPosted(StatusBarNotification statusBarNotification) {
        String smsPackage = Telephony.Sms.getDefaultSmsPackage(this);
        if (smsPackage == null || !smsPackage.equals(statusBarNotification.getPackageName())) return;

        Notification notification = statusBarNotification.getNotification();
        String message = notificationText(notification);
        if (message.isEmpty() || !BankSmsParser.looksLikeBankMessage(message)) return;
        if (isRefundOrReversal(message)) return;

        long receivedAt = statusBarNotification.getPostTime();
        BankSmsParser.ParsedTransaction parsed = BankSmsParser.parse(message, receivedAt);
        if (parsed != null) {
            database.addParsed(parsed, message);
        } else {
            database.addPending(bankName(message), BankSmsParser.sanitize(message), receivedAt);
        }
    }

    @Override
    public void onDestroy() {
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
                || lower.contains("冲正") || lower.contains("沖正");
    }

    private String bankName(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("港元") || lower.contains("hkd") || lower.contains("中銀香港")
                || lower.contains("中银香港")) return "中銀香港";
        return "工商銀行";
    }
}
