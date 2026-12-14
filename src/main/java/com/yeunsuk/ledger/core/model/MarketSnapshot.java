package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * 평가에 쓰는 현재가와 환율.
 *
 * @param prices  종목별 현재가 (거래 통화)
 * @param fxRates 통화별 원화 환율. KRW는 넣지 않아도 1로 본다
 */
public record MarketSnapshot(Map<InstrumentKey, BigDecimal> prices, Map<String, BigDecimal> fxRates) {

    public MarketSnapshot {
        prices = Map.copyOf(prices);
        fxRates = Map.copyOf(fxRates);
    }

    public Optional<Money> priceOf(InstrumentKey instrument) {
        return Optional.ofNullable(prices.get(instrument)).map(price -> new Money(price, instrument.currency()));
    }

    public Optional<BigDecimal> fxRateOf(String currency) {
        return currency.equals(Money.KRW) ? Optional.of(BigDecimal.ONE) : Optional.ofNullable(fxRates.get(currency));
    }
}
