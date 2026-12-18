package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 종목과 상관없는 현금 흐름.
 *
 * @param amountKrw 입금액, 환전에 쓴 원화, 세전 이용료. 달러 이용료는 입금일 환율로 바꾼 원화
 * @param taxKrw    이용료에서 뗀 세금. 나머지는 0
 * @param usd       환전으로 받은 달러, 달러로 받은 이용료(세전). 나머지는 0. 예수금 계산에 쓴다
 */
public record CashFlow(long id, long accountId, LocalDate date, CashFlowType type, BigDecimal amountKrw,
        BigDecimal taxKrw, BigDecimal usd, String sourceKey) {

    public CashFlow {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(sourceKey, "sourceKey");
        require(amountKrw.signum() > 0, "금액은 0보다 커야 합니다");
        require(taxKrw.signum() >= 0 && taxKrw.compareTo(amountKrw) <= 0, "세금은 0 이상이고 금액보다 작아야 합니다");
        require(type == CashFlowType.INTEREST || taxKrw.signum() == 0, "세금은 예탁금이용료에만 있습니다");
        require(switch (type) {
            case EXCHANGE -> usd.signum() > 0;
            case INTEREST -> usd.signum() >= 0;
            case DEPOSIT -> usd.signum() == 0;
        }, "달러 금액은 환전과 달러 이용료에만 있습니다");
    }

    public CashFlow withSourceKey(String newSourceKey) {
        return new CashFlow(id, accountId, date, type, amountKrw, taxKrw, usd, newSourceKey);
    }

    /** 세금을 뺀 원화 금액. */
    public Money netKrw() {
        return new Money(amountKrw.subtract(taxKrw), Money.KRW);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
