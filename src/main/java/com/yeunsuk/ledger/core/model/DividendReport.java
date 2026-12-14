package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * 세후 배당 분석 결과.
 *
 * @param monthlyKrw  월별 합계. 배당이 없는 달은 들어 있지 않다
 * @param lastYearKrw 최근 12개월 합계
 * @param yieldOnCost 최근 12개월 배당 ÷ 현재 보유 원가 (원화). 보유분이 없으면 빈 값
 */
public record DividendReport(
        SortedMap<YearMonth, Money> monthlyKrw,
        SortedMap<InstrumentKey, DividendSummary> byInstrument,
        Money totalKrw,
        Money lastYearKrw,
        Optional<BigDecimal> yieldOnCost) {

    public DividendReport {
        monthlyKrw = Collections.unmodifiableSortedMap(new TreeMap<>(monthlyKrw));
        byInstrument = Collections.unmodifiableSortedMap(new TreeMap<>(byInstrument));
    }
}
