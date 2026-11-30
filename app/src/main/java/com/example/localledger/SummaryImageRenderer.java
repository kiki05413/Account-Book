package com.example.localledger;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class SummaryImageRenderer {
    private static final int WIDTH = 1080;
    private static final int PADDING = 64;
    private static final int HEADER_HEIGHT = 430;
    private static final int SECTION_GAP = 28;
    private static final int BACKGROUND = 0xfff4f7f4;
    private static final int GREEN = 0xff176b5b;
    private static final int DARK_GREEN = 0xff104c42;
    private static final int INK = 0xff1d302b;
    private static final int MUTED = 0xff718078;
    private static final int OUTLINE = 0xffe1e9e3;
    private static final int WHITE = 0xffffffff;
    private static final int INCREASE = 0xffbd4b36;
    private static final int[] CATEGORY_COLORS = {
            0xff176b5b, 0xffe3a23b, 0xff6588c2, 0xffa276b5, 0xff9aa79f
    };
    private static final DecimalFormat INTEGER =
            new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat PERCENT =
            new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.US));

    private SummaryImageRenderer() {}

    static Bitmap render(String title, String comparisonLabel,
                         List<LedgerDatabase.Entry> expenses,
                         List<LedgerDatabase.Entry> previousExpenses, int periodDays) {
        List<String> currencies = currencies(expenses, previousExpenses);
        int height = HEADER_HEIGHT + SECTION_GAP
                + 56 + currencies.size() * 178 + SECTION_GAP
                + 56 + currencies.size() * 298 + SECTION_GAP
                + 56 + currencies.size() * 178 + SECTION_GAP
                + 56 + currencies.size() * 148 + PADDING;
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(BACKGROUND);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        drawHeader(canvas, paint, title, currencies, expenses);
        int y = HEADER_HEIGHT + SECTION_GAP;

        y = drawSectionTitle(canvas, paint, "交易次數 · 日均支出 · 最大單筆", y);
        for (String currency : currencies) {
            SummaryMetrics stats = new SummaryMetrics(currency, expenses, previousExpenses);
            drawKpis(canvas, paint, stats, periodDays, y);
            y += 178;
        }
        y += SECTION_GAP;

        y = drawSectionTitle(canvas, paint, "分類佔比", y);
        for (String currency : currencies) {
            SummaryMetrics stats = new SummaryMetrics(currency, expenses, previousExpenses);
            drawDonutPanel(canvas, paint, stats, y);
            y += 298;
        }
        y += SECTION_GAP;

        y = drawSectionTitle(canvas, paint, "有趣數據", y);
        for (String currency : currencies) {
            SummaryMetrics stats = new SummaryMetrics(currency, expenses, previousExpenses);
            drawFunFacts(canvas, paint, stats, y);
            y += 178;
        }
        y += SECTION_GAP;

        y = drawSectionTitle(canvas, paint, comparisonLabel, y);
        for (String currency : currencies) {
            SummaryMetrics stats = new SummaryMetrics(currency, expenses, previousExpenses);
            drawComparison(canvas, paint, stats, comparisonLabel, y);
            y += 148;
        }
        return bitmap;
    }
    private static List<String> currencies(List<LedgerDatabase.Entry> current,
                                           List<LedgerDatabase.Entry> previous) {
        List<String> currencies = new ArrayList<>();
        addCurrencies(currencies, current);
        addCurrencies(currencies, previous);
        if (currencies.isEmpty()) currencies.add("HKD");
        return currencies;
    }

    private static void addCurrencies(List<String> currencies, List<LedgerDatabase.Entry> entries) {
        for (LedgerDatabase.Entry entry : entries) {
            if (("HKD".equals(entry.currency) || "CNY".equals(entry.currency))
                    && !currencies.contains(entry.currency)) {
                currencies.add(entry.currency);
            }
        }
    }

    private static void drawHeader(Canvas canvas, Paint paint, String title,
                                   List<String> currencies, List<LedgerDatabase.Entry> expenses) {
        paint.setColor(GREEN);
        canvas.drawRect(0, 0, WIDTH, HEADER_HEIGHT, paint);
        paint.setColor(WHITE);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextSize(58);
        canvas.drawText(title, PADDING, 100, paint);
        paint.setTextSize(35);
        canvas.drawText("總支出", PADDING, 174, paint);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(25);
        canvas.drawText(expenses.size() + " 筆消費", WIDTH - PADDING - 230, 174, paint);

        if (currencies.size() == 1) {
            SummaryMetrics stats = new SummaryMetrics(currencies.get(0), expenses, new ArrayList<>());
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(76);
            canvas.drawText(currencySymbol(stats.currency) + money(stats.total), PADDING, 300, paint);
            paint.setTextSize(27);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText(currencyName(stats.currency), PADDING, 356, paint);
        } else {
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(46);
            int y = 266;
            for (String currency : currencies) {
                SummaryMetrics stats = new SummaryMetrics(currency, expenses, new ArrayList<>());
                canvas.drawText(currencyName(currency) + "  " + currencySymbol(currency)
                        + money(stats.total), PADDING, y, paint);
                y += 76;
            }
        }
        paint.setTextSize(22);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        canvas.drawText("本機記帳", PADDING, HEADER_HEIGHT - 30, paint);
    }

    private static int drawSectionTitle(Canvas canvas, Paint paint, String title, int y) {
        paint.setColor(DARK_GREEN);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextSize(34);
        canvas.drawText(title, PADDING, y + 40, paint);
        return y + 56;
    }

    private static void drawKpis(Canvas canvas, Paint paint, SummaryMetrics stats,
                                 int periodDays, int top) {
        drawPanel(canvas, paint, top, 162);
        drawCurrencyLabel(canvas, paint, stats.currency, PADDING + 24, top + 39);
        int[] left = {PADDING + 24, PADDING + 350, PADDING + 690};
        String[] values = {
                String.valueOf(stats.transactionCount),
                currencySymbol(stats.currency) + money(Math.round((double) stats.total / periodDays)),
                stats.largestMerchant == null ? "—"
                        : currencySymbol(stats.currency) + money(stats.largestAmount)
        };
        String[] labels = {"交易次數", "日均支出", "最大單筆"};
        for (int i = 0; i < left.length; i++) {
            paint.setColor(DARK_GREEN);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(34);
            canvas.drawText(values[i], left[i], top + 94, paint);
            paint.setColor(MUTED);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(23);
            canvas.drawText(labels[i], left[i], top + 132, paint);
        }
    }

    private static void drawDonutPanel(Canvas canvas, Paint paint, SummaryMetrics stats, int top) {
        drawPanel(canvas, paint, top, 278);
        drawCurrencyLabel(canvas, paint, stats.currency, PADDING + 24, top + 40);
        float centerX = PADDING + 150;
        float centerY = top + 170;
        float radius = 102;
        RectF bounds = new RectF(centerX - radius, centerY - radius,
                centerX + radius, centerY + radius);
        long categoryTotal = sum(stats.categories);
        float startAngle = -90;
        for (int i = 0; i < stats.categories.length; i++) {
            long amount = stats.categories[i];
            if (amount <= 0 || categoryTotal <= 0) continue;
            float sweep = (float) ((double) amount / categoryTotal * 360.0);
            paint.setColor(CATEGORY_COLORS[i]);
            canvas.drawArc(bounds, startAngle, sweep, true, paint);
            startAngle += sweep;
        }
        paint.setColor(WHITE);
        canvas.drawCircle(centerX, centerY, radius * 0.58f, paint);
        paint.setColor(DARK_GREEN);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextSize(26);
        canvas.drawText(money(categoryTotal), centerX, centerY + 9, paint);
        paint.setTextAlign(Paint.Align.LEFT);

        int legendX = PADDING + 300;
        int legendY = top + 82;
        for (int i = 0; i < SummaryMetrics.CATEGORY_NAMES.length; i++) {
            paint.setColor(CATEGORY_COLORS[i]);
            canvas.drawRoundRect(new RectF(legendX, legendY - 21, legendX + 22, legendY + 1),
                    5, 5, paint);
            paint.setColor(INK);
            paint.setTextSize(24);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText(SummaryMetrics.CATEGORY_NAMES[i], legendX + 38, legendY, paint);
            String share = categoryTotal == 0 ? "0.0%"
                    : PERCENT.format(stats.categories[i] * 100.0 / categoryTotal) + "%";
            paint.setColor(MUTED);
            canvas.drawText(currencySymbol(stats.currency) + money(stats.categories[i])
                    + "  " + share, WIDTH - PADDING - 300, legendY, paint);
            legendY += 42;
        }
    }

    private static void drawFunFacts(Canvas canvas, Paint paint, SummaryMetrics stats, int top) {
        drawPanel(canvas, paint, top, 162);
        int[] left = {PADDING + 24, PADDING + 350, PADDING + 690};
        String[] headings = {"最常光顧", "消費最多", "最大單筆"};
        String[] names = {
                stats.mostVisitedMerchant == null ? "—" : stats.mostVisitedMerchant,
                stats.topMerchant == null ? "—" : stats.topMerchant,
                stats.largestMerchant == null ? "—" : stats.largestMerchant
        };
        String[] values = {
                stats.mostVisitedMerchant == null ? "0 次" : stats.mostVisitedCount + " 次",
                stats.topMerchant == null ? currencySymbol(stats.currency) + "0"
                        : currencySymbol(stats.currency) + money(stats.topMerchantAmount),
                stats.largestMerchant == null ? currencySymbol(stats.currency) + "0"
                        : currencySymbol(stats.currency) + money(stats.largestAmount)
        };
        for (int i = 0; i < left.length; i++) {
            paint.setColor(MUTED);
            paint.setTextSize(23);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText(headings[i], left[i], top + 42, paint);
            paint.setColor(DARK_GREEN);
            paint.setTextSize(29);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            canvas.drawText(ellipsize(names[i], paint, 300), left[i], top + 88, paint);
            paint.setColor(INK);
            paint.setTextSize(23);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText(values[i], left[i], top + 128, paint);
        }
        drawCurrencyLabel(canvas, paint, stats.currency, WIDTH - PADDING - 90, top + 38);
    }

    private static void drawComparison(Canvas canvas, Paint paint, SummaryMetrics stats,
                                       String comparisonLabel, int top) {
        drawPanel(canvas, paint, top, 132);
        drawCurrencyLabel(canvas, paint, stats.currency, PADDING + 24, top + 38);
        long previous = stats.previousTotal;
        long difference = stats.total - previous;
        String result;
        int resultColor;
        if (previous == 0 && stats.total > 0) {
            result = "新增加支出  + " + currencySymbol(stats.currency) + money(difference);
            resultColor = INCREASE;
        } else if (difference > 0) {
            String percent = PERCENT.format(difference * 100.0 / previous);
            result = "↑ " + percent + "%    + " + currencySymbol(stats.currency) + money(difference);
            resultColor = INCREASE;
        } else if (difference < 0) {
            String percent = PERCENT.format(Math.abs(difference) * 100.0 / previous);
            result = "↓ " + percent + "%    省了 " + currencySymbol(stats.currency)
                    + money(Math.abs(difference));
            resultColor = DARK_GREEN;
        } else {
            result = (previous == 0 ? "暫無上期記錄" : "與上期持平")
                    + "    " + currencySymbol(stats.currency) + money(stats.total);
            resultColor = DARK_GREEN;
        }
        paint.setColor(resultColor);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextSize(34);
        canvas.drawText(ellipsize(result, paint, WIDTH - 2 * PADDING - 48),
                PADDING + 24, top + 91, paint);
        paint.setColor(MUTED);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(21);
        canvas.drawText(comparisonLabel + " · 上期 "
                + currencySymbol(stats.currency) + money(previous),
                PADDING + 24, top + 119, paint);
    }

    private static void drawCurrencyLabel(Canvas canvas, Paint paint, String currency, int x, int y) {
        paint.setColor(MUTED);
        paint.setTextSize(21);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        canvas.drawText(currencyName(currency), x, y, paint);
    }

    private static void drawPanel(Canvas canvas, Paint paint, int top, int height) {
        paint.setColor(WHITE);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(PADDING, top, WIDTH - PADDING, top + height),
                26, 26, paint);
        paint.setColor(OUTLINE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        canvas.drawRoundRect(new RectF(PADDING, top, WIDTH - PADDING, top + height),
                26, 26, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static long sum(long[] amounts) {
        long total = 0;
        for (long amount : amounts) total += amount;
        return total;
    }

    private static String ellipsize(String value, Paint paint, float maxWidth) {
        if (paint.measureText(value) <= maxWidth) return value;
        String ellipsis = "…";
        int end = value.length();
        while (end > 0 && paint.measureText(value, 0, end) + paint.measureText(ellipsis) > maxWidth) {
            end--;
        }
        return value.substring(0, end) + ellipsis;
    }

    private static String money(long minorUnits) {
        BigDecimal major = BigDecimal.valueOf(minorUnits, 2).setScale(0, RoundingMode.HALF_UP);
        return INTEGER.format(major);
    }

    private static String currencyName(String currency) {
        return "HKD".equals(currency) ? "港幣" : "人民幣";
    }

    private static String currencySymbol(String currency) {
        return "HKD".equals(currency) ? "HK$ " : "¥ ";
    }

}
