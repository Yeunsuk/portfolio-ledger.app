package com.yeunsuk.ledger.adapter.price;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.MarketQuotes;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.MarketQuotesProvider;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import org.springframework.stereotype.Component;

/**
 * 저장된 시세와 환율 중 가장 최근 값을 쓴다. 오래된 값이어도 쓰고, 기준일은 화면에 표시한다.
 * 먼저 달러 환율과, 거래한 적 있는 종목 중 자동 조회할 수 있는 종목의 가격을 받아 둔다.
 */
@Component
class StoredMarketQuotesProvider implements MarketQuotesProvider {

    private final PriceQuoteRepository prices;
    private final FxRateRepository fxRates;
    private final AutoFillFxRates autoFill;
    private final AutoFillPrices autoFillPrices;
    private final TransactionRepository transactions;

    StoredMarketQuotesProvider(PriceQuoteRepository prices, FxRateRepository fxRates, AutoFillFxRates autoFill,
            AutoFillPrices autoFillPrices, TransactionRepository transactions) {
        this.prices = prices;
        this.fxRates = fxRates;
        this.autoFill = autoFill;
        this.autoFillPrices = autoFillPrices;
        this.transactions = transactions;
    }

    @Override
    public MarketQuotes current() {
        autoFill.refreshCurrent(Market.US.currency());
        autoFillPrices.refresh(() -> transactions.findAll().stream()
                .map(Transaction::instrument).filter(autoFillPrices::supports).distinct().sorted().toList());
        return new MarketQuotes(prices.findLatest(), fxRates.findLatest());
    }
}
