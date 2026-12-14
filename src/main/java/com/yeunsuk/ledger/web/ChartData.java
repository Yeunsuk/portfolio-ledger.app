package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.DividendReport;
import com.yeunsuk.ledger.core.model.Money;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Chart.js에 넘길 값. 금액은 원 단위 정수로 반올림한다.
 * 색은 순위가 아니라 종목에 붙는다: 투입원금이 큰 7종목이 고정된 색 번호를 받고 나머지는 "기타"로 묶는다.
 */
final class ChartData {

    private static final int MAX_COLORED = 7;
    private static final String OTHER = "기타";
    private static final int OTHER_SLOT = 0;

    private final PortfolioView view;
    private final Map<String, Integer> slots = new HashMap<>();

    ChartData(PortfolioView view) {
        this.view = view;
        Map<String, Money> principal = new TreeMap<>();
        view.rows().forEach(row -> principal.merge(
                row.instrument().symbol(), row.position().krw().investedPrincipal(), Money::plus));
        List<String> colored = principal.entrySet().stream()
                .sorted(Map.Entry.<String, Money>comparingByValue(Comparator.comparing(Money::amount)).reversed())
                .limit(MAX_COLORED)
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        for (int i = 0; i < colored.size(); i++) {
            slots.put(colored.get(i), i + 1);
        }
    }

    /** 종목별 비중. */
    Map<String, Object> allocation() {
        Map<String, Money> parts = new LinkedHashMap<>();
        view.sharesByInstrument().forEach(share -> parts.merge(seriesOf(share.name()), share.value(), Money::plus));
        List<String> labels = sortedWithOtherLast(parts.keySet().stream());
        return Map.of(
                "labels", labels,
                "values", labels.stream().map(label -> won(parts.get(label))).toList(),
                "slots", labels.stream().map(this::slot).toList());
    }

    /** 최근 12개월의 월별 배당. 배당이 없는 달은 0. */
    Map<String, Object> recentDividends() {
        YearMonth last = YearMonth.from(view.today());
        List<YearMonth> months = months(last.minusMonths(11), last);
        return Map.of(
                "labels", months.stream().map(YearMonth::toString).toList(),
                "series", List.of(Map.of("name", "세후 배당", "slot", 1, "values", months.stream()
                        .map(month -> won(view.dividends().monthlyKrw().getOrDefault(month, Money.zero(Money.KRW))))
                        .toList())));
    }

    /** 첫 배당부터 이번 달까지 월별 배당을 종목별로 쌓는다. */
    Map<String, Object> dividendsByInstrument() {
        DividendReport report = view.dividends();
        if (report.monthlyKrw().isEmpty()) {
            return Map.of("labels", List.of(), "series", List.of());
        }
        YearMonth thisMonth = YearMonth.from(view.today());
        YearMonth lastPaid = report.monthlyKrw().lastKey();
        List<YearMonth> months =
                months(report.monthlyKrw().firstKey(), lastPaid.isAfter(thisMonth) ? lastPaid : thisMonth);

        List<Map<String, Object>> series = new ArrayList<>();
        for (String name : sortedWithOtherLast(
                report.byInstrument().keySet().stream().map(key -> seriesOf(key.symbol())))) {
            List<Long> values = months.stream()
                    .map(month -> won(report.monthlyByInstrument().getOrDefault(month, new TreeMap<>())
                            .entrySet().stream()
                            .filter(entry -> seriesOf(entry.getKey().symbol()).equals(name))
                            .map(Map.Entry::getValue)
                            .reduce(Money.zero(Money.KRW), Money::plus)))
                    .toList();
            series.add(Map.of("name", name, "slot", slot(name), "values", values));
        }
        return Map.of("labels", months.stream().map(YearMonth::toString).toList(), "series", series);
    }

    private String seriesOf(String symbol) {
        return slots.containsKey(symbol) ? symbol : OTHER;
    }

    private int slot(String name) {
        return slots.getOrDefault(name, OTHER_SLOT);
    }

    /** 색 번호 순서로 늘어놓아 이웃한 색이 잘 구분되게 한다. */
    private List<String> sortedWithOtherLast(Stream<String> names) {
        return names.distinct()
                .sorted(Comparator.comparing(name -> slot(name) == OTHER_SLOT ? Integer.MAX_VALUE : slot(name)))
                .toList();
    }

    private static List<YearMonth> months(YearMonth first, YearMonth last) {
        return Stream.iterate(first, month -> !month.isAfter(last), month -> month.plusMonths(1)).toList();
    }

    private static long won(Money money) {
        return money.amount().setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
