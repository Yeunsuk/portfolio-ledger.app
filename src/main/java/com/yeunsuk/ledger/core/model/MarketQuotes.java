package com.yeunsuk.ledger.core.model;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 평가에 쓸 최신 시세와 환율. 종목마다, 통화마다 하나씩이며 기준일을 함께 가진다. */
public record MarketQuotes(List<PriceQuote> prices, List<FxRate> fxRates) {

    public MarketQuotes {
        prices = List.copyOf(prices);
        fxRates = List.copyOf(fxRates);
    }

    /** 액면분할 전 가격을 뺀다. 분할 뒤의 수량에 곱하면 평가액이 몇 배로 틀어진다. */
    public MarketQuotes withoutPreSplitPrices(Collection<Transaction> ledger) {
        Map<InstrumentKey, LocalDate> lastSplit = new HashMap<>();
        ledger.stream()
                .filter(transaction -> transaction.type() == TransactionType.SPLIT)
                .forEach(split -> lastSplit.merge(split.instrument(), split.tradeDate(),
                        (a, b) -> a.isAfter(b) ? a : b));
        return new MarketQuotes(prices.stream()
                .filter(quote -> !quote.date().isBefore(
                        lastSplit.getOrDefault(quote.instrument(), LocalDate.MIN)))
                .toList(), fxRates);
    }

    public MarketSnapshot snapshot() {
        return new MarketSnapshot(
                prices.stream().collect(Collectors.toMap(PriceQuote::instrument, PriceQuote::price)),
                fxRates.stream().collect(Collectors.toMap(FxRate::currency, FxRate::rate)));
    }
}
