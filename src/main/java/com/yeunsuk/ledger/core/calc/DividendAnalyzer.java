package com.yeunsuk.ledger.core.calc;

import com.yeunsuk.ledger.core.model.DividendReport;
import com.yeunsuk.ledger.core.model.DividendSummary;
import com.yeunsuk.ledger.core.model.DividendYear;
import com.yeunsuk.ledger.core.model.Holding;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 세후 배당을 월별·종목별로 집계하고 배당수익률(YoC)을 구한다 (DESIGN.md 6장). */
public final class DividendAnalyzer {

    /**
     * 한국 거주자의 미국 배당 원천징수율 (한미 조세조약). 증권사 파일에 세후 금액만 있는 미국 배당(tax가 0)은
     * 이 비율로 세금을 추정한다. 배당 일부가 원금 반환(ROC)인 종목은 실제 세금이 더 적다.
     */
    public static final BigDecimal US_WITHHOLDING = new BigDecimal("0.15");

    /**
     * @param holdings 현재 보유분. 같은 종목이 여러 계좌에 있으면 원가를 합친다
     * @param asOf     기준일. 최근 12개월은 (기준일 − 12개월, 기준일]이다
     */
    public DividendReport analyze(Collection<Transaction> transactions, Collection<Holding> holdings, LocalDate asOf) {
        List<Transaction> dividends = transactions.stream()
                .filter(t -> t.type() == TransactionType.DIVIDEND)
                .toList();
        List<Transaction> lastYear = dividends.stream()
                .filter(t -> t.tradeDate().isAfter(asOf.minusMonths(12)) && !t.tradeDate().isAfter(asOf))
                .toList();

        SortedMap<YearMonth, Money> monthlyKrw = new TreeMap<>();
        SortedMap<YearMonth, SortedMap<InstrumentKey, Money>> monthlyByInstrument = new TreeMap<>();
        for (Transaction dividend : dividends) {
            YearMonth month = YearMonth.from(dividend.tradeDate());
            monthlyKrw.merge(month, netKrw(dividend), Money::plus);
            monthlyByInstrument.computeIfAbsent(month, key -> new TreeMap<>())
                    .merge(dividend.instrument(), netKrw(dividend), Money::plus);
        }

        SortedMap<InstrumentKey, DividendSummary> byInstrument = new TreeMap<>();
        dividends.stream()
                .collect(Collectors.groupingBy(Transaction::instrument))
                .forEach((instrument, own) -> byInstrument.put(instrument,
                        summarize(instrument, own, lastYear, holdings)));

        Money lastYearKrw = sum(lastYear, DividendAnalyzer::netKrw, Money.KRW);
        Money totalCostKrw = sum(holdings, Holding::costKrw, Money.KRW);
        return new DividendReport(monthlyKrw, monthlyByInstrument, byInstrument,
                sum(dividends, DividendAnalyzer::netKrw, Money.KRW), lastYearKrw, yieldOnCost(lastYearKrw, totalCostKrw),
                yearly(dividends));
    }

    private static SortedMap<Year, DividendYear> yearly(List<Transaction> dividends) {
        SortedMap<Year, DividendYear> years = new TreeMap<>();
        dividends.stream()
                .collect(Collectors.groupingBy(t -> Year.from(t.tradeDate())))
                .forEach((year, own) -> {
                    Money net = sum(own, DividendAnalyzer::netKrw, Money.KRW);
                    Money actualTax = sum(own, t -> new Money(t.tax(), t.currency()).toKrw(t.fxRate()), Money.KRW);
                    Money estimated = sum(own, DividendAnalyzer::estimatedTaxKrw, Money.KRW);
                    Money tax = actualTax.plus(estimated);
                    years.put(year, new DividendYear(net.plus(tax), tax, estimated, net));
                });
        return years;
    }

    /** 세후 금액만 있는 미국 배당의 원천징수 추정액: 세후 × 15 ÷ 85. */
    static Money estimatedTaxKrw(Transaction dividend) {
        if (dividend.market() != Market.US || dividend.tax().signum() != 0) {
            return Money.zero(Money.KRW);
        }
        BigDecimal share = US_WITHHOLDING.divide(BigDecimal.ONE.subtract(US_WITHHOLDING), Money.PRECISION);
        return netKrw(dividend).times(share);
    }

    private static DividendSummary summarize(InstrumentKey instrument, List<Transaction> own,
            List<Transaction> lastYear, Collection<Holding> holdings) {
        String currency = instrument.currency();
        Money ownLastYear = sum(lastYear.stream().filter(t -> t.instrument().equals(instrument)).toList(),
                Transaction::netProceeds, currency);
        Money cost = sum(holdings.stream().filter(h -> h.instrument().equals(instrument)).toList(),
                Holding::cost, currency);
        return new DividendSummary(sum(own, Transaction::netProceeds, currency),
                sum(own, DividendAnalyzer::netKrw, Money.KRW), ownLastYear, yieldOnCost(ownLastYear, cost));
    }

    private static Money netKrw(Transaction dividend) {
        return dividend.netProceeds().toKrw(dividend.fxRate());
    }

    private static Optional<BigDecimal> yieldOnCost(Money dividend, Money cost) {
        return cost.isZero() ? Optional.empty() : Optional.of(dividend.ratioTo(cost));
    }

    private static <T> Money sum(Collection<T> items, Function<T, Money> toMoney, String currency) {
        return items.stream().map(toMoney).reduce(Money.zero(currency), Money::plus);
    }
}
