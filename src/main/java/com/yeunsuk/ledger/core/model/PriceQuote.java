package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 어느 날짜의 종목 가격.
 *
 * @param price      거래 통화 기준
 * @param recordedAt 입력하거나 조회한 시각
 */
public record PriceQuote(
        InstrumentKey instrument, LocalDate date, BigDecimal price, QuoteSource source, Instant recordedAt) {

    public PriceQuote {
        Objects.requireNonNull(instrument, "instrument");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(recordedAt, "recordedAt");
        if (price.signum() <= 0) {
            throw new IllegalArgumentException("현재가는 0보다 커야 합니다");
        }
    }
}
