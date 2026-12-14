package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.CashReport;
import com.yeunsuk.ledger.core.model.DividendReport;
import com.yeunsuk.ledger.core.model.DividendSummary;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.MarketQuotes;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Portfolio;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.PriceQuote;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** 화면 하나를 그리는 데 쓰는 계산 결과. */
record PortfolioView(Portfolio portfolio, DividendReport dividends, CashReport cash, MarketQuotes quotes, LocalDate today) {

    /** 보유 현황 표의 한 줄. weight는 보유분이 없으면 빈 값. */
    record Row(Account account, Position position, Optional<BigDecimal> weight) {

        public InstrumentKey instrument() {
            return position.holding().instrument();
        }

        /** 원화 평균단가. 매수 당시 환율로 환산한 원가가 기준이다. */
        public Optional<Money> averagePriceKrw() {
            return perShare(Optional.of(position.krw().remainingCost()));
        }

        /** 원화로 환산한 현재가. */
        public Optional<Money> priceKrw() {
            return perShare(position.krw().marketValue());
        }

        private Optional<Money> perShare(Optional<Money> value) {
            return position.holding().isEmpty()
                    ? Optional.empty() : value.map(money -> money.dividedBy(position.holding().quantity()));
        }
    }

    /** 비중 한 조각. */
    record Share(String name, Money value, BigDecimal weight) {
    }

    /** 종목 손익에 예탁금이용료를 더한 총손익. */
    Optional<Money> totalProfit() {
        return portfolio.total().totalProfit().map(profit -> profit.plus(cash.interest()));
    }

    Optional<BigDecimal> returnRate() {
        Money principal = portfolio.total().investedPrincipal();
        return principal.isZero() ? Optional.empty() : totalProfit().map(profit -> profit.ratioTo(principal));
    }

    /** 모든 보유 종목의 시세를 알면 평가액, 하나라도 모르면 원가로 비중을 구한다. */
    boolean weighsByMarketValue() {
        return portfolio.total().marketValue().isPresent();
    }

    List<Row> rows() {
        Money total = weighsByMarketValue()
                ? portfolio.total().marketValue().orElseThrow() : portfolio.total().remainingCost();
        List<Row> rows = new ArrayList<>();
        portfolio.accounts().forEach(account -> account.positions().forEach(position -> rows.add(new Row(
                account.account(), position,
                position.holding().isEmpty() || total.isZero()
                        ? Optional.empty() : Optional.of(weighedValue(position).ratioTo(total))))));
        return rows;
    }

    /** 큰 순서. 여러 계좌에 있는 종목은 합친다. */
    List<Share> sharesByInstrument() {
        return shares(position -> position.holding().instrument().symbol());
    }

    List<Share> sharesByMarket(Formats formats) {
        return shares(position -> formats.market(position.holding().instrument().market()));
    }

    private List<Share> shares(Function<Position, String> name) {
        Map<String, Money> values = new LinkedHashMap<>();
        rows().stream()
                .filter(row -> row.weight().isPresent())
                .forEach(row -> values.merge(name.apply(row.position()), weighedValue(row.position()), Money::plus));
        Money total = values.values().stream().reduce(Money.zero(Money.KRW), Money::plus);
        return values.entrySet().stream()
                .map(entry -> new Share(entry.getKey(), entry.getValue(), entry.getValue().ratioTo(total)))
                .sorted(Comparator.comparing(Share::weight).reversed())
                .toList();
    }

    private Money weighedValue(Position position) {
        return weighsByMarketValue() ? position.krw().marketValue().orElseThrow() : position.krw().remainingCost();
    }

    List<InstrumentKey> heldInstruments() {
        return rows().stream()
                .filter(row -> !row.position().holding().isEmpty())
                .map(Row::instrument)
                .distinct()
                .sorted()
                .toList();
    }

    /** 평가에 쓴 시세의 기준일. 종목마다 다르면 "가장 이른 날 ~ 가장 늦은 날". */
    Optional<String> priceAsOf() {
        List<InstrumentKey> held = heldInstruments();
        List<LocalDate> dates = quotes.prices().stream()
                .filter(quote -> held.contains(quote.instrument()))
                .map(PriceQuote::date)
                .sorted()
                .toList();
        if (dates.isEmpty()) {
            return Optional.empty();
        }
        LocalDate first = dates.getFirst();
        LocalDate last = dates.getLast();
        return Optional.of(first.equals(last) ? first.toString() : first + " ~ " + last);
    }

    /** 평가에 쓴 환율. 외화 종목을 보유하지 않으면 빈 목록. */
    List<FxRate> fxRatesInUse() {
        List<String> currencies = heldInstruments().stream().map(InstrumentKey::currency).toList();
        return quotes.fxRates().stream().filter(rate -> currencies.contains(rate.currency())).toList();
    }

    /** 현재가나 환율이 없어 평가하지 못한 종목 코드. */
    List<String> unpricedSymbols() {
        return rows().stream()
                .filter(row -> row.position().krw().marketValue().isEmpty())
                .map(row -> row.instrument().symbol())
                .distinct()
                .toList();
    }

    Optional<Row> row(long accountId, Market market, String symbol) {
        InstrumentKey key = new InstrumentKey(market, symbol);
        return rows().stream()
                .filter(row -> row.account().id() == accountId && row.instrument().equals(key))
                .findFirst();
    }

    Optional<DividendSummary> dividendOf(InstrumentKey instrument) {
        return Optional.ofNullable(dividends.byInstrument().get(instrument));
    }
}
