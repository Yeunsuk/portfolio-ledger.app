package com.yeunsuk.ledger.core.calc;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountPortfolio;
import com.yeunsuk.ledger.core.model.FxBreakdown;
import com.yeunsuk.ledger.core.model.Holding;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.LedgerException;
import com.yeunsuk.ledger.core.model.MarketSnapshot;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Portfolio;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.ProfitSummary;
import com.yeunsuk.ledger.core.model.Transaction;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** 거래 원장에서 보유 현황과 손익을 계산한다 (DESIGN.md 6장). */
public final class PortfolioCalculator {

    /** 같은 날 거래는 등록 순서(id)대로 적용한다. */
    private static final Comparator<Transaction> LEDGER_ORDER =
            Comparator.comparing(Transaction::tradeDate).thenComparingLong(Transaction::id);

    /**
     * 평균단가는 계좌별로 따로 계산하고, 합계는 원화로 더한다.
     * 보유 종목의 현재가나 환율이 없으면 0으로 보지 않고 평가액과 총손익을 빈 값으로 둔다.
     *
     * @throws LedgerException 원장이 모순될 때 (초과 매도 등)
     */
    public Portfolio calculate(List<Account> accounts, List<Transaction> transactions, MarketSnapshot market) {
        Map<Long, Map<InstrumentKey, Tally>> tallies = new LinkedHashMap<>();
        for (Account account : accounts) {
            tallies.put(account.id(), new TreeMap<>());
        }
        for (Transaction transaction : transactions.stream().sorted(LEDGER_ORDER).toList()) {
            Map<InstrumentKey, Tally> accountTallies = tallies.get(transaction.accountId());
            if (accountTallies == null) {
                throw new IllegalArgumentException("계좌를 찾을 수 없습니다: accountId=" + transaction.accountId());
            }
            try {
                accountTallies.computeIfAbsent(transaction.instrument(), Tally::new).apply(transaction);
            } catch (IllegalArgumentException e) {
                throw new LedgerException(transaction, e);
            }
        }

        List<AccountPortfolio> results = new ArrayList<>();
        ProfitSummary total = ProfitSummary.zero(Money.KRW);
        for (Account account : accounts) {
            List<Position> positions = tallies.get(account.id()).values().stream()
                    .map(tally -> tally.evaluate(market))
                    .toList();
            ProfitSummary accountTotal = positions.stream()
                    .map(Position::krw)
                    .reduce(ProfitSummary.zero(Money.KRW), ProfitSummary::plus);
            results.add(new AccountPortfolio(account, positions, accountTotal));
            total = total.plus(accountTotal);
        }
        return new Portfolio(results, total);
    }

    /** 계좌 하나, 종목 하나의 누적 상태. */
    private static final class Tally {

        private Holding holding;
        private Money soldCost;
        private Money soldCostKrw = Money.zero(Money.KRW);
        private Money realized;
        private Money netDividend;
        private Money netDividendKrw = Money.zero(Money.KRW);
        private FxBreakdown realizedBreakdown = FxBreakdown.ZERO;

        Tally(InstrumentKey instrument) {
            Money zero = Money.zero(instrument.currency());
            holding = Holding.empty(instrument);
            soldCost = zero;
            realized = zero;
            netDividend = zero;
        }

        void apply(Transaction transaction) {
            switch (transaction.type()) {
                case BUY, TRANSFER_IN -> holding = holding.add(
                        transaction.quantity(), transaction.grossCost(), transaction.fxRate());
                case SELL -> sell(transaction);
                case DIVIDEND -> {
                    netDividend = netDividend.plus(transaction.netProceeds());
                    netDividendKrw = netDividendKrw.plus(transaction.netProceeds().toKrw(transaction.fxRate()));
                }
                case SPLIT -> holding = holding.split(transaction.quantity());
                // 출고는 손익이 아니므로 soldCost에도 넣지 않는다. 그래서 순투입원금에서 빠진다
                case TRANSFER_OUT -> holding = holding.remove(transaction.quantity());
                case FEE, TAX_ADJUST -> realize(transaction.netProceeds(), Money.zero(transaction.currency()),
                        Money.zero(Money.KRW), transaction.fxRate());
            }
        }

        private void sell(Transaction transaction) {
            Holding after = holding.remove(transaction.quantity());
            Money deducted = holding.cost().minus(after.cost());
            Money deductedKrw = holding.costKrw().minus(after.costKrw());

            holding = after;
            soldCost = soldCost.plus(deducted);
            soldCostKrw = soldCostKrw.plus(deductedKrw);
            realize(transaction.netProceeds().minus(deducted), deducted, deductedKrw, transaction.fxRate());
        }

        private void realize(Money profit, Money cost, Money costKrw, BigDecimal fxRate) {
            realized = realized.plus(profit);
            realizedBreakdown = realizedBreakdown.plus(FxBreakdown.of(profit, cost, costKrw, fxRate));
        }

        Position evaluate(MarketSnapshot market) {
            InstrumentKey instrument = holding.instrument();
            Optional<Money> marketValue = holding.isEmpty()
                    ? Optional.of(Money.zero(instrument.currency()))
                    : market.priceOf(instrument).map(price -> price.times(holding.quantity()));
            Optional<BigDecimal> fxRate = holding.isEmpty()
                    ? Optional.of(BigDecimal.ONE) // 평가할 것이 없어 환율도 필요 없다
                    : market.fxRateOf(instrument.currency());
            Optional<Money> marketValueKrw = marketValue.flatMap(value -> fxRate.map(value::toKrw));
            Optional<FxBreakdown> unrealizedBreakdown = marketValue.flatMap(value -> fxRate.map(rate ->
                    FxBreakdown.of(value.minus(holding.cost()), holding.cost(), holding.costKrw(), rate)));
            // 원화 실현손익 = 순매도대금 × 매도일 환율 − 차감된 원화 원가 = 주가 손익 + 환차손익
            return new Position(
                    holding,
                    new ProfitSummary(marketValue, holding.cost(), soldCost, realized, netDividend),
                    new ProfitSummary(marketValueKrw, holding.costKrw(), soldCostKrw,
                            realizedBreakdown.total(), netDividendKrw),
                    unrealizedBreakdown,
                    realizedBreakdown);
        }
    }
}
