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
    static final String OCTOPUS_TOPUP = "OCTOPUS_TOPUP";

    private static final Pattern HK_AMOUNT = Pattern.compile(
            "(?:港元|港幣|HKD)[\\s:：]*\\$?([0-9][0-9,]*(?:\\.\\d{1,2})?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MERCHANT_LABEL = Pattern.compile(
            "(?:(?:商戶|商店|商户|Merchant)\\s*[:：]\\s*|\\bAt\\s+)" +
                    "(.+?)(?:[。,.，;；|]|$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OCTOPUS_CONTEXT_AMOUNT = Pattern.compile(
            "(?:加值|增值|消費|消费|付款|支付|交易|車費|车费|交通|扣款|Transfer|top.?up|add\\s+value)" +
                    "[^\\d]{0,40}(?:HKD|港元|港幣)[\\s:：]*\\$?([0-9][0-9,]*(?:\\.\\d{1,2})?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OCTOPUS_PLACE_PAYMENT = Pattern.compile(
            "在\\s*([^\\s:：，,;；]+)\\s+支付\\s+(?:HKD|港元|港幣)[\\s:：]*\\$?" +
                    "([0-9][0-9,]*(?:\\.\\d{1,2})?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GENERIC_FINANCIAL_ENGLISH = Pattern.compile(
            "\\b(?:purchase|payment|paid|spent|debit|transfer|withdrawal|cash withdrawal|fee|top.?up|reload)\\b",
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
    private static final Pattern ENGLISH_ACCOUNT = Pattern.compile(
            "(?i)\\b(?:account|card)(?:\\s+(?:number|no\\.?|ending(?:\\s+in)?))?\\s*[:#-]?\\s*[0-9*Xx…·-]{2,}" +
                    "(?:\\s+[0-9*Xx…·-]{2,})*");
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");
    private static final Pattern BALANCE = Pattern.compile(
            "(余额|餘額)\\s*[0-9][0-9,]*(?:\\.\\d{1,2})?\\s*(?:元|港元|HKD|CNY)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ENGLISH_BALANCE = Pattern.compile(
            "(?i)\\b(?:available\\s+)?balance\\s*[:：]?\\s*(?:HKD|CNY|RMB|USD)?\\s*\\$?[0-9][0-9,]*(?:\\.\\d{1,2})?");

    private BankSmsParser() {}

    static ParsedTransaction parse(String message, long receivedAtMillis) {
        if (message == null || message.trim().isEmpty()) return null;

        String bank;
        String currency;
        if (containsAny(message, "中銀香港", "中银香港", "香港中銀", "香港中银", "BOC Hong Kong")) {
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
        return looksLikeFinancialNotification(message);
    }

    static boolean looksLikeFinancialNotification(String message) {
        if (message == null) return false;
        return isOutbound(message) || GENERIC_FINANCIAL_ENGLISH.matcher(message).find();
    }

    static String sourceName(String message) {
        if (containsAny(message, "中銀香港", "中银香港", "香港中銀", "香港中银", "BOC Hong Kong")) {
            return "中銀香港";
        }
        if (containsAny(message, "工商銀行", "工商银行", "ICBC")) return "工商銀行";
        return "其他短信";
    }

    static ParsedTransaction parseOctopus(String message, long receivedAtMillis) {
        if (message == null || !containsAny(message, "HKD", "港元", "港幣")) return null;

        Matcher placePayment = OCTOPUS_PLACE_PAYMENT.matcher(message);
        boolean hasPlacePayment = placePayment.find();
        String place = hasPlacePayment ? placePayment.group(1).trim() : null;
        String type;
        String category;
        if (containsAny(message, "自動增值", "自动增值", "增值", "加值", "top-up", "top up",
                "reload", "add value")) {
            type = OCTOPUS_TOPUP;
            category = "八達通加值";
        } else if (containsAny(message, "退款", "退回", "取消", "撤銷", "撤销", "refund", "reversal")) {
            return null;
        } else if (containsAny(message, "轉賬", "轉帳", "轉出", "转账", "转出", "transfer")) {
            if (!containsAny(message, "轉出", "转出", "至", "給", "给", "to ", "sent")) return null;
            type = TRANSFER;
            category = "轉賬";
        } else if (containsAny(message, "交通", "車費", "车费", "乘車", "乘车", "搭車", "搭车",
                "車資", "车资", "公交", "小巴", "巴士", "transit", "transport", "fare", "journey")
                || (place != null && isTransitPlace(place))) {
            type = EXPENSE;
            category = "交通";
        } else if (place != null && isDiningPlace(place)) {
            type = EXPENSE;
            category = "餐飲";
        } else if (containsAny(message, "消費", "消费", "購物", "购物", "付款", "支付",
                "交易", "扣款", "purchase", "payment", "paid", "spent", "merchant")) {
            type = EXPENSE;
            category = "購物";
        } else {
            return null;
        }

        Matcher amountMatcher = hasPlacePayment ? placePayment : octopusAmountMatcher(message);
        if (amountMatcher == null) return null;
        long amountMinor;
        try {
            String amountText = amountMatcher.group(hasPlacePayment ? 2 : 1);
            amountMinor = new BigDecimal(amountText.replace(",", ""))
                    .setScale(2).movePointRight(2).longValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            return null;
        }
        if (amountMinor <= 0) return null;

        return new ParsedTransaction("八達通", "HKD", type, category,
                place == null ? extractOctopusMerchant(message) : place,
                amountMinor, parseDate(message, receivedAtMillis));
    }

    static boolean looksLikeOctopusEvent(String message) {
        if (!containsAny(message, "HKD", "港元", "港幣")) return false;
        return looksLikeFinancialNotification(message)
                || containsAny(message, "增值", "加值", "車費", "车费", "交通", "乘車", "乘车",
                "搭車", "搭车", "車資", "车资", "消費", "消费", "購物", "购物", "付款",
                "支付", "交易", "扣款", "轉賬", "轉帳", "转账", "top-up", "top up", "reload",
                "add value", "refund");
    }

    static String sanitize(String message) {
        if (message == null) return "";
        String clean = ACCOUNT.matcher(message).replaceAll("$1[已遮蔽]");
        clean = ENGLISH_ACCOUNT.matcher(clean).replaceAll("[redacted account]");
        clean = BALANCE.matcher(clean).replaceAll("$1[已遮蔽]");
        clean = ENGLISH_BALANCE.matcher(clean).replaceAll("balance [redacted]");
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
                "提现", "現金提取", "手續費", "手续费", "服務費", "服务费",
                "扣帳", "扣账", "付款", "支付")
                || (containsAny(message, "轉賬", "轉帳", "转账") && message.contains("至"));
    }

    private static Matcher octopusAmountMatcher(String message) {
        Matcher contextual = OCTOPUS_CONTEXT_AMOUNT.matcher(message);
        if (contextual.find()) return contextual;

        Matcher allAmounts = HK_AMOUNT.matcher(message);
        if (!allAmounts.find()) return null;
        if (allAmounts.find()) return null;
        Matcher single = HK_AMOUNT.matcher(message);
        single.find();
        return single;
    }

    private static String extractOctopusMerchant(String message) {
        Matcher labeled = MERCHANT_LABEL.matcher(message);
        if (labeled.find()) return labeled.group(1).trim();
        Matcher parenthetical = PARENTHETICAL.matcher(message);
        while (parenthetical.find()) {
            String value = parenthetical.group(1) != null ? parenthetical.group(1) : parenthetical.group(2);
            if (value != null && !value.isEmpty()) return value.trim();
        }
        return "八達通交易";
    }

    private static boolean isTransitPlace(String place) {
        return containsAny(place, "小巴", "巴士", "地鐵", "港鐵", "的士", "公交", "交通", "車站", "车站");
    }

    private static boolean isDiningPlace(String place) {
        return containsAny(place, "餐飲", "餐饮", "食肆", "餐廳", "餐厅", "咖啡", "茶餐廳", "茶餐厅");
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
        if (type.equals(OCTOPUS_TOPUP)) return "八達通加值";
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
