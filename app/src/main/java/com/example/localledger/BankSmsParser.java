package com.example.localledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BankSmsParser {
    static final String EXPENSE = "EXPENSE";
    static final String TRANSFER = "TRANSFER";
    static final String WITHDRAWAL = "WITHDRAWAL";
    static final String FEE = "FEE";

    private static final Pattern HK_AMOUNT = Pattern.compile(
            "(?:港元|HKD)\\s*([0-9][0-9,]*(?:\\.\\d{1,2})?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ICBC_AMOUNT = Pattern.compile(
            "(?:支出|扣款|转出|轉出|转账|轉賬|提款|取款|提现|現金提取|手續費|手续费)[^0-9]{0,100}" +
                    "([0-9][0-9,]*(?:\\.\\d{1,2})?)\\s*元");
    private static final Pattern DATE = Pattern.compile(
            "(\\d{1,2})月(\\d{1,2})日(?:\\s*(\\d{1,2}):(\\d{2}))?");
    private static final Pattern PARENTHETICAL = Pattern.compile("\\(([^)]*)\\)|（([^）]*)）");
    private static final Pattern ACCOUNT = Pattern.compile(
            "(尾号|尾碼|卡号|卡號|账号|帳號|账户|賬戶)\\s*[0-9*Xx…·-]{2,}" +
                    "(?:\\s+[0-9*Xx…·-]{2,})*");
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");
    private static final Pattern BALANCE = Pattern.compile(
            "(余额|餘額)\\s*[0-9][0-9,]*(?:\\.\\d{1,2})?\\s*(?:元|港元|HKD|CNY)?",
            Pattern.CASE_INSENSITIVE);

    private BankSmsParser() {}

    static ParsedTransaction parse(String message, long receivedAtMillis) {
        if (message == null || message.trim().isEmpty()) return null;

        String bank;
        String currency;
        if (containsAny(message, "港元", "HKD", "中銀香港", "中银香港")) {
            bank = "中銀香港";
            currency = "HKD";
        } else if (containsAny(message, "工商銀行", "工商银行", "ICBC")) {
            bank = "工商銀行";
            currency = "CNY";
        } else {
            return null;
        }

        String type = transactionType(message);
        if (type == null) return null;

        Matcher amountMatcher = (currency.equals("HKD") ? HK_AMOUNT : ICBC_AMOUNT).matcher(message);
        if (!amountMatcher.find()) return null;

        long amountMinor;
        try {
            amountMinor = new BigDecimal(amountMatcher.group(1).replace(",", ""))
                    .setScale(2)
                    .movePointRight(2)
                    .longValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            return null;
        }
        if (amountMinor <= 0) return null;

        long transactionAt = parseDate(message, receivedAtMillis);
        String merchant = extractMerchant(message, type);
        String category = defaultCategory(type, merchant);
        return new ParsedTransaction(bank, currency, type, category, merchant, amountMinor, transactionAt);
    }

    static boolean looksLikeBankMessage(String message) {
        if (message == null) return false;
        boolean knownBank = containsAny(message, "工商銀行", "工商银行", "ICBC", "中銀香港", "中银香港")
                || containsAny(message, "港元", "HKD");
        return knownBank && isOutbound(message);
    }

    static String sanitize(String message) {
        if (message == null) return "";
        String clean = ACCOUNT.matcher(message).replaceAll("$1[已遮蔽]");
        clean = BALANCE.matcher(clean).replaceAll("$1[已遮蔽]");
        clean = LONG_NUMBER.matcher(clean).replaceAll("[已遮蔽]");
        return clean.length() > 500 ? clean.substring(0, 500) : clean;
    }

    private static String transactionType(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (containsAny(lower, "手續費", "手续费", "服務費", "服务费")) return FEE;
        if (containsAny(lower, "取現", "取现", "提款", "取款", "提现", "現金提取", "atm")) return WITHDRAWAL;
        if (containsAny(lower, "轉賬", "轉帳", "转账", "自動轉賬", "自动转账")
                && (containsAny(lower, "自動轉賬", "自动转账", "支出", "扣款", "轉出", "转出", "至"))) {
            return TRANSFER;
        }
        if (containsAny(lower, "消費", "消费", "簽賬", "签账")) return EXPENSE;
        return null;
    }

    private static boolean isOutbound(String message) {
        return containsAny(message, "支出", "扣款", "消費", "消费", "簽賬", "签账",
                "自動轉賬", "自动转账", "轉出", "转出", "提款", "取款", "取現", "取现",
                "提现", "現金提取", "手續費", "手续费", "服務費", "服务费")
                || (containsAny(message, "轉賬", "轉帳", "转账") && message.contains("至"));
    }

    private static long parseDate(String message, long receivedAtMillis) {
        Matcher matcher = DATE.matcher(message);
        if (!matcher.find()) return receivedAtMillis;

        try {
            ZoneId zone = ZoneId.systemDefault();
            LocalDate receivedDate = Instant.ofEpochMilli(receivedAtMillis).atZone(zone).toLocalDate();
            int month = Integer.parseInt(matcher.group(1));
            int day = Integer.parseInt(matcher.group(2));
            int hour = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
            int minute = matcher.group(4) == null ? 0 : Integer.parseInt(matcher.group(4));
            int year = Year.from(receivedDate).getValue();
            LocalDateTime dateTime = LocalDateTime.of(year, month, day, hour, minute);
            if (dateTime.toLocalDate().isAfter(receivedDate.plusDays(1))) {
                dateTime = dateTime.minusYears(1);
            }
            return dateTime.atZone(zone).toInstant().toEpochMilli();
        } catch (RuntimeException exception) {
            return receivedAtMillis;
        }
    }

    private static String extractMerchant(String message, String type) {
        Matcher parenthetical = PARENTHETICAL.matcher(message);
        String bracketed = null;
        while (parenthetical.find()) {
            String value = parenthetical.group(1) != null ? parenthetical.group(1) : parenthetical.group(2);
            if (value != null && !value.isEmpty()) {
                bracketed = value.trim();
                if (containsAny(bracketed, "消費", "消费")) {
                    String merchant = bracketed.replaceFirst("^(消費|消费)", "").trim();
                    return merchant.isEmpty() ? "未提供商戶" : merchant;
                }
            }
        }
        if (type.equals(TRANSFER)) {
            Matcher recipient = Pattern.compile("至\\s*(.+?)(?:\\s*[（(]([^）)]*)[）)]|[。.]?$)").matcher(message);
            if (recipient.find() && recipient.group(2) != null) return recipient.group(2).trim();
            if (bracketed != null) return bracketed;
        }
        return bracketed == null ? "未提供商戶" : bracketed;
    }

    private static String defaultCategory(String type, String merchant) {
        if (type.equals(TRANSFER)) return "轉賬";
        if (type.equals(WITHDRAWAL)) return "取現";
        if (type.equals(FEE)) return "手續費";
        String value = merchant.toLowerCase(Locale.ROOT);
        if (containsAny(value, "餐", "咖啡", "茶", "飯", "食", "food", "cafe")) return "餐飲";
        if (containsAny(value, "的士", "出租", "地鐵", "交通", "巴士", "uber", "滴滴")) return "交通";
        if (containsAny(value, "拼多多", "淘宝", "淘寶", "京東", "京东", "購物", "购物")) return "購物";
        if (containsAny(value, "電影", "电影", "遊戲", "游戏", "娛樂", "娱乐")) return "娛樂";
        if (containsAny(value, "醫院", "医院", "診所", "诊所", "藥房", "药房")) return "醫療";
        if (containsAny(value, "酒店", "機票", "机票", "旅遊", "旅游")) return "旅遊";
        if (containsAny(value, "水電", "水电", "電信", "电信", "超市", "便利店")) return "生活";
        return "其他";
    }

    private static boolean containsAny(String value, String... words) {
        String normalized = value.toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (normalized.contains(word.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    static final class ParsedTransaction {
        final String bank;
        final String currency;
        final String type;
        final String category;
        final String merchant;
        final long amountMinor;
        final long transactionAt;

        ParsedTransaction(String bank, String currency, String type, String category,
                          String merchant, long amountMinor, long transactionAt) {
            this.bank = bank;
            this.currency = currency;
            this.type = type;
            this.category = category;
            this.merchant = merchant;
            this.amountMinor = amountMinor;
            this.transactionAt = transactionAt;
        }
    }
}
