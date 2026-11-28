package com.example.localledger;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

final class TransactionDateTime {
    private TransactionDateTime() {}

    static long onDatePreservingTime(LocalDate date, long originalTimestamp, ZoneId zone) {
        LocalTime originalTime = Instant.ofEpochMilli(originalTimestamp).atZone(zone).toLocalTime();
        return date.atTime(originalTime).atZone(zone).toInstant().toEpochMilli();
    }
}
