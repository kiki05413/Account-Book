package com.example.localledger;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;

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
        String message = "11月24日賬戶123…456自動轉賬港元25.00至xx x**** x*** x* (PayMe)。";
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
}
