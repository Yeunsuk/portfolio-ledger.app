package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * 증권 계좌에 주식을 사지 않고 남아 있는 돈 (DESIGN.md 6장).
 *
 * @param krw 원화 예수금
 * @param usd 달러 예수금
 */
public record CashBalance(Money krw, Money usd) {

    public static final String USD = Market.US.currency();

    public CashBalance {
        Objects.requireNonNull(krw, "krw");
        Objects.requireNonNull(usd, "usd");
        if (!krw.currency().equals(Money.KRW) || !usd.currency().equals(USD)) {
            throw new IllegalArgumentException("예수금 통화가 맞지 않습니다: " + krw + ", " + usd);
        }
    }

    public static CashBalance zero() {
        return new CashBalance(Money.zero(Money.KRW), Money.zero(USD));
    }

    public Money of(String currency) {
        return currency.equals(USD) ? usd : krw;
    }

    /** 같은 통화 예수금에 더한다. */
    public CashBalance plusMoney(Money money) {
        return money.currency().equals(USD)
                ? new CashBalance(krw, usd.plus(money)) : new CashBalance(krw.plus(money), usd);
    }

    /** 달러를 현재 환율로 바꿔 더한 원화 금액. 달러가 있는데 환율을 모르면 빈 값. */
    public Optional<Money> totalKrw(Optional<BigDecimal> usdRate) {
        if (usd.isZero()) {
            return Optional.of(krw);
        }
        return usdRate.map(rate -> krw.plus(usd.toKrw(rate)));
    }
}
