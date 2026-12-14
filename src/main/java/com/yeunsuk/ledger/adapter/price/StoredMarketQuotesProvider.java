package com.yeunsuk.ledger.adapter.price;

import com.yeunsuk.ledger.core.model.MarketQuotes;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.MarketQuotesProvider;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import org.springframework.stereotype.Component;

/** 저장된 시세와 환율 중 가장 최근 값을 쓴다. 오래된 값이어도 쓰고, 기준일은 화면에 표시한다. */
@Component
class StoredMarketQuotesProvider implements MarketQuotesProvider {

    private final PriceQuoteRepository prices;
    private final FxRateRepository fxRates;

    StoredMarketQuotesProvider(PriceQuoteRepository prices, FxRateRepository fxRates) {
        this.prices = prices;
        this.fxRates = fxRates;
    }

    @Override
    public MarketQuotes current() {
        return new MarketQuotes(prices.findLatest(), fxRates.findLatest());
    }
}
