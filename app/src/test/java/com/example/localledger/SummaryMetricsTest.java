package com.example.localledger;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class SummaryMetricsTest {
    @Test
    public void metricsSeparateCurrenciesAndSummarizeMerchantAndCategorySpend() {
        LedgerDatabase.Entry first = entry("HKD", "McDonald's", "餐飲", 12000);
        LedgerDatabase.Entry second = entry("HKD", "MCDONALD'S", "餐飲", 8000);
        LedgerDatabase.Entry third = entry("HKD", "HKTVmall", "購物", 93000);
        LedgerDatabase.Entry fourth = entry("HKD", "Pharmacy", "生活", 10000);
        LedgerDatabase.Entry fifth = entry("CNY", "McDonald's", "餐飲", 50000);

        SummaryMetrics hkd = new SummaryMetrics("HKD",
                Arrays.asList(first, second, third, fourth),
                Collections.singletonList(entry("HKD", "Old", "其他", 10000)));
        SummaryMetrics cny = new SummaryMetrics("CNY",
                Collections.singletonList(fifth), Collections.emptyList());

        assertEquals(123000, hkd.total);
        assertEquals(10000, hkd.previousTotal);
        assertEquals(4, hkd.transactionCount);
        assertEquals("McDonald's", hkd.mostVisitedMerchant);
        assertEquals(2, hkd.mostVisitedCount);
        assertEquals("HKTVmall", hkd.topMerchant);
        assertEquals(93000, hkd.topMerchantAmount);
        assertEquals("HKTVmall", hkd.largestMerchant);
        assertEquals(93000, hkd.categories[2]);
        assertEquals(20000, hkd.categories[0]);
        assertEquals(10000, hkd.categories[4]);
        assertEquals(50000, cny.total);
        assertEquals(1, cny.transactionCount);
        assertEquals(0, cny.categories[2]);
        assertEquals(50000, cny.categories[0]);
    }

    private LedgerDatabase.Entry entry(String currency, String merchant, String category, long amount) {
        return new LedgerDatabase.Entry(1, "Bank", currency, BankSmsParser.EXPENSE,
                category, merchant, amount, 0);
    }
}
