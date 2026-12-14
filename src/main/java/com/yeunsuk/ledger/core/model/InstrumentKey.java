package com.yeunsuk.ledger.core.model;

import java.util.Comparator;
import java.util.Objects;

/** 종목 식별자. 국내 코드의 앞자리 0을 보존하려고 symbol은 문자열로 둔다. */
public record InstrumentKey(Market market, String symbol) implements Comparable<InstrumentKey> {

    private static final Comparator<InstrumentKey> ORDER =
            Comparator.comparing(InstrumentKey::market).thenComparing(InstrumentKey::symbol);

    public InstrumentKey {
        Objects.requireNonNull(market, "market");
        Objects.requireNonNull(symbol, "symbol");
        if (symbol.isBlank()) {
            throw new IllegalArgumentException("종목 코드가 비어 있습니다");
        }
    }

    public String currency() {
        return market.currency();
    }

    @Override
    public int compareTo(InstrumentKey other) {
        return ORDER.compare(this, other);
    }
}
