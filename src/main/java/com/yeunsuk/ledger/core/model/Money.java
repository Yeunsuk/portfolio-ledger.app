package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

/**
 * 통화가 붙은 금액. 통화가 다른 금액끼리는 연산할 수 없다.
 * 반올림은 하지 않으며, 나눗셈만 유효숫자 34자리로 계산한다. 표시용 반올림은 화면의 몫이다.
 */
public record Money(BigDecimal amount, String currency) {

    public static final String KRW = "KRW";
    public static final MathContext PRECISION = MathContext.DECIMAL128;

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        // 1.5와 1.50이 equals로 같도록 정규화한다
        amount = amount.stripTrailingZeros();
    }

    public static Money zero(String currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount), currency);
    }

    public Money times(BigDecimal factor) {
        return new Money(amount.multiply(factor), currency);
    }

    public Money dividedBy(BigDecimal divisor) {
        return new Money(amount.divide(divisor, PRECISION), currency);
    }

    /** 같은 통화 금액에 대한 비율. */
    public BigDecimal ratioTo(Money other) {
        requireSameCurrency(other);
        return amount.divide(other.amount, PRECISION);
    }

    public Money toKrw(BigDecimal fxRate) {
        return new Money(amount.multiply(fxRate), KRW);
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    private void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("통화가 다릅니다: " + currency + ", " + other.currency);
        }
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + currency;
    }
}
