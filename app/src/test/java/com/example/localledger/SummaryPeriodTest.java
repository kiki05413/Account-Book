package com.example.localledger;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SummaryPeriodTest {
    @Test
    public void weeksRunMondayThroughSundayAndNavigateByWeeks() {
        SummaryPeriod period = SummaryPeriod.weekContaining(LocalDate.of(2026, 11, 29));

        assertEquals(LocalDate.of(2026, 11, 23), period.startDate);
        assertEquals(LocalDate.of(2026, 11, 30), period.endDateExclusive);
        assertEquals(LocalDate.of(2026, 11, 16), period.previous().startDate);
        assertEquals(LocalDate.of(2026, 11, 30), period.next().startDate);
        assertTrue(period.weekly);
    }

    @Test
    public void monthsUseCalendarBoundariesAndNavigateAcrossYears() {
        SummaryPeriod period = SummaryPeriod.monthContaining(LocalDate.of(2026, 1, 31));

        assertEquals(LocalDate.of(2026, 1, 1), period.startDate);
        assertEquals(LocalDate.of(2026, 2, 1), period.endDateExclusive);
        assertEquals(LocalDate.of(2025, 12, 1), period.previous().startDate);
        assertEquals(LocalDate.of(2026, 2, 1), period.next().startDate);
        assertEquals("2026 年 1 月", period.rangeLabel());
    }

    @Test
    public void imageTitlesAndComparisonLabelsMatchSelectedPeriod() {
        SummaryPeriod month = SummaryPeriod.monthContaining(LocalDate.of(2026, 11, 29));
        SummaryPeriod week = SummaryPeriod.weekContaining(LocalDate.of(2026, 12, 31));
        SummaryPeriod day = SummaryPeriod.dayContaining(LocalDate.of(2026, 11, 30));

        assertEquals("2026年11月", month.imageTitle());
        assertEquals("較上月", month.comparisonLabel());
        assertEquals("2026年12月28日–2027年1月3日", week.imageTitle());
        assertEquals("較上週", week.comparisonLabel());
        assertEquals(7, week.days());
        assertEquals("2026年11月30日", day.imageTitle());
        assertEquals("較昨日", day.comparisonLabel());
        assertEquals(1, day.days());
        assertEquals(LocalDate.of(2026, 11, 29), day.previous().startDate);
        assertEquals(LocalDate.of(2026, 12, 1), day.next().startDate);
    }
}
