package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Map;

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

    public Money priceOf(InstrumentKey instrument) {
        BigDecimal price = prices.get(instrument);
        if (price == null) {
            throw new IllegalArgumentException("현재가가 없습니다: " + instrument.symbol());
        }
        return new Money(price, instrument.currency());
    }

    public BigDecimal fxRateOf(String currency) {
        if (currency.equals(Money.KRW)) {
            return BigDecimal.ONE;
        }
        BigDecimal rate = fxRates.get(currency);
        if (rate == null) {
            throw new IllegalArgumentException("현재 환율이 없습니다: " + currency);
        }
        return rate;
    }
}
