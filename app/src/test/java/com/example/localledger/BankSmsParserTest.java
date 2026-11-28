package com.example.localledger;

import org.junit.Test;

import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BankSmsParserTest {
    @Test
    public void parsesIcbcConsumptionAndCategorizesMerchant() {
        long received = LocalDate.of(2026, 11, 19).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        BankSmsParser.ParsedTransaction result = BankSmsParser.parse(
                "尾號1234卡11月19日21:14支出(消費財付通-拼多多平台商戶)12.34元，餘額987.65元。【工商銀行】",
                received);

        assertNotNull(result);
        assertEquals("工商銀行", result.bank);
        assertEquals("CNY", result.currency);
        assertEquals(BankSmsParser.EXPENSE, result.type);
        assertEquals("購物", result.category);
        assertEquals("財付通-拼多多平台商戶", result.merchant);
        assertEquals(1234, result.amountMinor);
    }

    @Test
    public void parsesBocHongKongTransferWithoutSavingAccountDetails() {
        long received = LocalDate.of(2026, 11, 24).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        String message = "中銀香港 11月24日賬戶123…456自動轉賬港元25.00至xx x**** x*** x* (PayMe)。";
        BankSmsParser.ParsedTransaction result = BankSmsParser.parse(message, received);

        assertNotNull(result);
        assertEquals("中銀香港", result.bank);
        assertEquals("HKD", result.currency);
        assertEquals(BankSmsParser.TRANSFER, result.type);
        assertEquals("PayMe", result.merchant);
        assertEquals(2500, result.amountMinor);
        assertTrue(BankSmsParser.sanitize(message).contains("賬戶[已遮蔽]"));
    }

    @Test
    public void unknownDebitFormatIsNotGuessedAsARecordedTransaction() {
        String message = "【工商銀行】卡消費支出 12.34";
        long received = System.currentTimeMillis();

        assertTrue(BankSmsParser.looksLikeBankMessage(message));
        assertNull(BankSmsParser.parse(message, received));
    }

    @Test
    public void doesNotTreatIncomingTransferAsMonthlyOutflow() {
        assertFalse(BankSmsParser.looksLikeBankMessage("【工商銀行】轉賬收入人民幣100.00元"));
    }

    @Test
    public void recognizesUppercaseHkdCurrencyCode() {
        BankSmsParser.ParsedTransaction result = BankSmsParser.parse(
                "中銀香港 HKD 9.99 消費便利店", System.currentTimeMillis());

        assertNotNull(result);
        assertEquals("HKD", result.currency);
        assertEquals(999, result.amountMinor);
    }

    @Test
    public void usesNotificationDateWhenMessageHasNoTransactionDate() {
        long received = LocalDate.of(2026, 11, 24).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        BankSmsParser.ParsedTransaction result = BankSmsParser.parse(
                "【工商銀行】支出(消費咖啡店)8.50元", received);

        assertNotNull(result);
        assertEquals(received, result.transactionAt);
    }

    @Test
    public void capturesUnknownFinancialSmsForReviewInsteadOfIgnoringIt() {
        String message = "Card purchase HKD 18.50 at Corner Shop";

        assertTrue(BankSmsParser.looksLikeFinancialNotification(message));
        assertNull(BankSmsParser.parse(message, System.currentTimeMillis()));
        assertEquals("其他短信", BankSmsParser.sourceName(message));
    }

    @Test
    public void parsesOctopusRetailAndTransitTransactions() {
        BankSmsParser.ParsedTransaction retail = BankSmsParser.parseOctopus(
                "八達通商店消費 HKD 18.50 Merchant: Corner Shop", System.currentTimeMillis());
        BankSmsParser.ParsedTransaction transit = BankSmsParser.parseOctopus(
                "八達通交通車費 HKD 12.00", System.currentTimeMillis());

        assertNotNull(retail);
        assertEquals("八達通", retail.bank);
        assertEquals("HKD", retail.currency);
        assertEquals(BankSmsParser.EXPENSE, retail.type);
        assertEquals("購物", retail.category);
        assertEquals("Corner Shop", retail.merchant);
        assertEquals(1850, retail.amountMinor);
        assertNotNull(transit);
        assertEquals("交通", transit.category);
        assertEquals(1200, transit.amountMinor);
    }

    @Test
    public void parsesOctopusTopUpAndUsesTransactionAmountInsteadOfBalance() {
        BankSmsParser.ParsedTransaction result = BankSmsParser.parseOctopus(
                "八達通自動增值 HKD 100.00；餘額 HKD 225.00", System.currentTimeMillis());

        assertNotNull(result);
        assertEquals(BankSmsParser.OCTOPUS_TOPUP, result.type);
        assertEquals("八達通加值", result.category);
        assertEquals(10000, result.amountMinor);
    }

    @Test
    public void leavesAmbiguousOctopusAmountsForManualReview() {
        assertNull(BankSmsParser.parseOctopus(
                "八達通 HKD 10.00 paid；HKD 50.00 balance", System.currentTimeMillis()));
    }

    @Test
    public void redactsEnglishAccountAndBalanceFromPendingNotification() {
        String clean = BankSmsParser.sanitize(
                "Card ending in 1234 purchase failed; available balance HKD 1,234.50");

        assertFalse(clean.contains("1234"));
        assertFalse(clean.contains("1,234.50"));
        assertTrue(clean.contains("redacted account"));
        assertTrue(clean.contains("balance [redacted]"));
    }

    @Test
    public void parsesOctopusRestaurantPlaceAndTransactionAmount() {
        String message = "八達通：在餐飲 支付 HKD 18.5 餘額：HKD 225.0";
        BankSmsParser.ParsedTransaction result = BankSmsParser.parseOctopus(message, System.currentTimeMillis());

        assertTrue(BankSmsParser.looksLikeOctopusEvent(message));
        assertNotNull(result);
        assertEquals(BankSmsParser.EXPENSE, result.type);
        assertEquals("餐飲", result.category);
        assertEquals("餐飲", result.merchant);
        assertEquals(1850, result.amountMinor);
    }

    @Test
    public void parsesOctopusMinibusPlaceAndTransactionAmount() {
        String message = "八達通：在小巴 支付 HKD 6.5 餘額：HKD 225.0";
        BankSmsParser.ParsedTransaction result = BankSmsParser.parseOctopus(message, System.currentTimeMillis());

        assertTrue(BankSmsParser.looksLikeOctopusEvent(message));
        assertNotNull(result);
        assertEquals(BankSmsParser.EXPENSE, result.type);
        assertEquals("交通", result.category);
        assertEquals("小巴", result.merchant);
        assertEquals(650, result.amountMinor);
    }

    @Test
    public void editingTransactionDatePreservesOriginalLocalTimeAndMilliseconds() {
        long original = Instant.parse("2026-11-19T13:14:37.123Z").toEpochMilli();
        long updated = TransactionDateTime.onDatePreservingTime(
                LocalDate.of(2026, 11, 20), original, ZoneOffset.UTC);

        assertEquals(Instant.parse("2026-11-20T13:14:37.123Z").toEpochMilli(), updated);
    }

    @Test
    public void editingWithSameDatePreservesExactOriginalTimestamp() {
        long original = Instant.parse("2026-11-19T13:14:37.123Z").toEpochMilli();

        assertEquals(original, TransactionDateTime.onDatePreservingTime(
                LocalDate.of(2026, 11, 19), original, ZoneOffset.UTC));
    }
}
