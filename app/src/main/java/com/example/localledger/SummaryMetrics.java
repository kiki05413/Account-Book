package com.example.localledger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SummaryMetrics {
    static final String[] CATEGORY_NAMES = {"餐飲", "交通", "購物", "娛樂", "其他"};

    final String currency;
    final long[] categories = new long[CATEGORY_NAMES.length];
    final int transactionCount;
    final long total;
    final long previousTotal;
    final String mostVisitedMerchant;
    final int mostVisitedCount;
    final String topMerchant;
    final long topMerchantAmount;
    final String largestMerchant;
    final long largestAmount;

    SummaryMetrics(String currency, List<LedgerDatabase.Entry> current,
                   List<LedgerDatabase.Entry> previous) {
        this.currency = currency;
        Map<String, MerchantStats> merchants = new LinkedHashMap<>();
        long currentTotal = 0;
        long currentPreviousTotal = 0;
        int count = 0;
        String biggestMerchant = null;
        long biggestAmount = 0;
        for (LedgerDatabase.Entry entry : current) {
            if (!currency.equals(entry.currency)) continue;
            count++;
            currentTotal += entry.amountMinor;
            categories[categoryIndex(entry.category)] += entry.amountMinor;
            if (biggestMerchant == null || entry.amountMinor > biggestAmount) {
                biggestMerchant = entry.merchant;
                biggestAmount = entry.amountMinor;
            }
            String key = entry.merchant.trim().toLowerCase(Locale.ROOT);
            MerchantStats merchant = merchants.get(key);
            if (merchant == null) {
                merchant = new MerchantStats(entry.merchant);
                merchants.put(key, merchant);
            }
            merchant.count++;
            merchant.amount += entry.amountMinor;
        }
        for (LedgerDatabase.Entry entry : previous) {
            if (currency.equals(entry.currency)) currentPreviousTotal += entry.amountMinor;
        }

        MerchantStats frequent = null;
        MerchantStats highest = null;
        for (MerchantStats merchant : merchants.values()) {
            if (frequent == null || merchant.count > frequent.count) frequent = merchant;
            if (highest == null || merchant.amount > highest.amount) highest = merchant;
        }
        transactionCount = count;
        total = currentTotal;
        previousTotal = currentPreviousTotal;
        mostVisitedMerchant = frequent == null ? null : frequent.name;
        mostVisitedCount = frequent == null ? 0 : frequent.count;
        topMerchant = highest == null ? null : highest.name;
        topMerchantAmount = highest == null ? 0 : highest.amount;
        largestMerchant = biggestMerchant;
        largestAmount = biggestAmount;
    }

    private static int categoryIndex(String category) {
        String group;
        if (category.contains("餐") || category.contains("咖啡") || category.contains("食")) {
            group = "餐飲";
        } else if (category.contains("交通") || category.contains("車") || category.contains("車資")) {
            group = "交通";
        } else if (category.contains("購物") || category.contains("購") || category.contains("網購")) {
            group = "購物";
        } else if (category.contains("娛樂") || category.contains("遊戲") || category.contains("電影")) {
            group = "娛樂";
        } else {
            group = "其他";
        }
        for (int i = 0; i < CATEGORY_NAMES.length; i++) {
            if (CATEGORY_NAMES[i].equals(group)) return i;
        }
        return CATEGORY_NAMES.length - 1;
    }

    private static final class MerchantStats {
        final String name;
        int count;
        long amount;

        MerchantStats(String name) {
            this.name = name;
        }
    }
}
