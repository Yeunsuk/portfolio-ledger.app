package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 어느 날짜의 원화 환율.
 *
 * @param rate       외화 1단위의 원화 값
 * @param recordedAt 입력하거나 조회한 시각
 */
public record FxRate(String currency, LocalDate date, BigDecimal rate, QuoteSource source, Instant recordedAt) {

    public FxRate {
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(recordedAt, "recordedAt");
        if (currency.equals(Money.KRW)) {
            throw new IllegalArgumentException("원화 환율은 항상 1이라 저장하지 않습니다");
        }
        if (rate.signum() <= 0) {
            throw new IllegalArgumentException("환율은 0보다 커야 합니다");
        }
    }
}
