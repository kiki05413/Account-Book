package com.example.localledger;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

final class SummaryPeriod {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    final boolean weekly;
    final boolean daily;
    final LocalDate startDate;
    final LocalDate endDateExclusive;

    private SummaryPeriod(boolean weekly, boolean daily, LocalDate startDate, LocalDate endDateExclusive) {
        this.weekly = weekly;
        this.daily = daily;
        this.startDate = startDate;
        this.endDateExclusive = endDateExclusive;
    }

    static SummaryPeriod weekContaining(LocalDate date) {
        LocalDate start = date.with(DayOfWeek.MONDAY);
        return new SummaryPeriod(true, false, start, start.plusWeeks(1));
    }

    static SummaryPeriod monthContaining(LocalDate date) {
        YearMonth month = YearMonth.from(date);
        return new SummaryPeriod(false, false, month.atDay(1), month.plusMonths(1).atDay(1));
    }

    static SummaryPeriod dayContaining(LocalDate date) {
        return new SummaryPeriod(false, true, date, date.plusDays(1));
    }

    SummaryPeriod previous() {
        if (daily) return dayContaining(startDate.minusDays(1));
        return weekly ? weekContaining(startDate.minusWeeks(1))
                : monthContaining(startDate.minusMonths(1));
    }

    SummaryPeriod next() {
        if (daily) return dayContaining(startDate.plusDays(1));
        return weekly ? weekContaining(startDate.plusWeeks(1))
                : monthContaining(startDate.plusMonths(1));
    }

    long startMillis(ZoneId zone) {
        return startDate.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    long endMillis(ZoneId zone) {
        return endDateExclusive.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    String rangeLabel() {
        if (daily) return startDate.format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日"));
        if (!weekly) return startDate.format(DateTimeFormatter.ofPattern("yyyy 年 M 月"));
        return startDate.format(DATE_FORMAT) + " 至 "
                + endDateExclusive.minusDays(1).format(DATE_FORMAT);
    }

    String imageTitle() {
        if (daily) return startDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日"));
        if (!weekly) return startDate.format(DateTimeFormatter.ofPattern("yyyy年M月"));
        LocalDate lastDay = endDateExclusive.minusDays(1);
        String start = startDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日"));
        DateTimeFormatter endFormatter = startDate.getYear() != lastDay.getYear()
                ? DateTimeFormatter.ofPattern("yyyy年M月d日")
                : startDate.getMonth() == lastDay.getMonth()
                ? DateTimeFormatter.ofPattern("d日")
                : DateTimeFormatter.ofPattern("M月d日");
        String end = lastDay.format(endFormatter);
        return start + "–" + end;
    }

    String displayTitle() {
        if (daily) return "每日消費總結";
        return weekly ? "每週消費總結" : "每月消費總結";
    }

    String comparisonLabel() {
        if (daily) return "較昨日";
        return weekly ? "較上週" : "較上月";
    }

    int days() {
        return (int) ChronoUnit.DAYS.between(startDate, endDateExclusive);
    }
}
