package com.yeunsuk.ledger.core.calc;

import static com.yeunsuk.ledger.core.TestTransactions.JNJ;
import static com.yeunsuk.ledger.core.TestTransactions.MAIN;
import static com.yeunsuk.ledger.core.TestTransactions.SAMSUNG;
import static com.yeunsuk.ledger.core.TestTransactions.SECOND;
import static com.yeunsuk.ledger.core.TestTransactions.buy;
import static com.yeunsuk.ledger.core.TestTransactions.dec;
import static com.yeunsuk.ledger.core.TestTransactions.dividend;
import static com.yeunsuk.ledger.core.TestTransactions.krw;
import static com.yeunsuk.ledger.core.TestTransactions.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.yeunsuk.ledger.core.model.DividendReport;
import com.yeunsuk.ledger.core.model.DividendSummary;
import com.yeunsuk.ledger.core.model.DividendYear;
import com.yeunsuk.ledger.core.model.Holding;
import com.yeunsuk.ledger.core.model.Transaction;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

/** DESIGN.md 6장 배당 골든 케이스. */
class DividendAnalyzerTest {

    private static final LocalDate AS_OF = LocalDate.parse("2026-01-10");

    private static final List<Transaction> TRANSACTIONS = List.of(
            buy(1, MAIN, "2024-12-02", JNJ, "10", "34", "340", "0", "1300"),
            // 정확히 12개월 전 입금분은 최근 12개월에 들어가지 않는다. 8.5 × 1400 = 11,900
            dividend(2, MAIN, "2025-01-10", JNJ, "10", "1.5", "1400"),
            // 17 × 1450 = 24,650
            dividend(3, MAIN, "2025-12-10", JNJ, "20", "3", "1450"),
            // 5,000 − 770 = 4,230
            dividend(4, MAIN, "2025-12-20", SAMSUNG, "5000", "770", "1"));

    private static final List<Holding> HOLDINGS = List.of(
            new Holding(JNJ, dec("10"), usd("340"), krw("442000")),
            new Holding(SAMSUNG, dec("4"), krw("280000"), krw("280000")));

    private final DividendAnalyzer analyzer = new DividendAnalyzer();

    @Test
    void 월별_세후_배당을_입금일_환율로_환산해_합산한다() {
        DividendReport report = analyzer.analyze(TRANSACTIONS, HOLDINGS, AS_OF);

        assertThat(report.monthlyKrw()).containsExactly(
                entry(YearMonth.of(2025, 1), krw("11900")),
                entry(YearMonth.of(2025, 12), krw("28880")));
        assertThat(report.monthlyByInstrument().get(YearMonth.of(2025, 12))).containsExactly(
                entry(SAMSUNG, krw("4230")), entry(JNJ, krw("24650")));
        assertThat(report.totalKrw()).isEqualTo(krw("40780"));
        assertThat(report.lastYearKrw()).isEqualTo(krw("28880"));
    }

    @Test
    void 연도별로_세전과_원천징수를_나눈다() {
        DividendReport report = analyzer.analyze(TRANSACTIONS, HOLDINGS, AS_OF);

        // 2025 세금: JNJ 1.5 × 1400 + 3 × 1450 = 6,450, 삼성전자 770
        DividendYear year = report.yearly().get(Year.of(2025));
        assertThat(year.netKrw()).isEqualTo(krw("40780"));
        assertThat(year.taxKrw()).isEqualTo(krw("7220"));
        assertThat(year.grossKrw()).isEqualTo(krw("48000"));
        assertThat(year.hasEstimate()).isFalse();
    }

    @Test
    void 세금이_없는_미국_배당은_원천징수_15퍼센트로_추정한다() {
        // 증권사 파일처럼 세후 8.5만 있다. 8.5 × 1400 = 11,900, 추정 세금 11,900 × 15 ÷ 85 = 2,100
        DividendYear year = analyzer.analyze(List.of(dividend(1, MAIN, "2025-01-10", JNJ, "8.5", "0", "1400")),
                HOLDINGS, AS_OF).yearly().get(Year.of(2025));

        assertThat(year.hasEstimate()).isTrue();
        assertThat(year.estimatedTaxKrw().amount().setScale(0, RoundingMode.HALF_UP)).isEqualByComparingTo("2100");
        assertThat(year.grossKrw().amount().setScale(0, RoundingMode.HALF_UP)).isEqualByComparingTo("14000");
        assertThat(year.netKrw()).isEqualTo(krw("11900"));
    }

    @Test
    void 종목별_누적_배당을_거래_통화와_원화로_보여준다() {
        DividendSummary jnj = analyzer.analyze(TRANSACTIONS, HOLDINGS, AS_OF).byInstrument().get(JNJ);

        assertThat(jnj.total()).isEqualTo(usd("25.5"));
        assertThat(jnj.totalKrw()).isEqualTo(krw("36550"));
        assertThat(jnj.lastYear()).isEqualTo(usd("17"));
    }

    @Test
    void 전체_YoC는_원화_종목별_YoC는_거래_통화_기준이다() {
        DividendReport report = analyzer.analyze(TRANSACTIONS, HOLDINGS, AS_OF);

        // 28,880 ÷ (442,000 + 280,000)
        assertThat(report.yieldOnCost().orElseThrow()).isEqualByComparingTo("0.04");
        // 17 ÷ 340
        assertThat(report.byInstrument().get(JNJ).yieldOnCost().orElseThrow()).isEqualByComparingTo("0.05");
        // 4,230 ÷ 280,000
        assertThat(report.byInstrument().get(SAMSUNG).yieldOnCost().orElseThrow()
                .setScale(6, RoundingMode.HALF_UP)).isEqualByComparingTo("0.015107");
    }

    @Test
    void 여러_계좌에_나눠_가진_종목은_원가를_합쳐_YoC를_구한다() {
        DividendReport report = analyzer.analyze(
                List.of(dividend(1, MAIN, "2025-12-10", JNJ, "10", "0", "1400"),
                        dividend(2, SECOND, "2025-12-10", JNJ, "10", "0", "1400")),
                List.of(new Holding(JNJ, dec("5"), usd("100"), krw("130000")),
                        new Holding(JNJ, dec("5"), usd("300"), krw("390000"))),
                AS_OF);

        // 20 ÷ 400
        assertThat(report.byInstrument().get(JNJ).yieldOnCost().orElseThrow()).isEqualByComparingTo("0.05");
    }

    @Test
    void 이미_전량_매도한_종목은_YoC가_없다() {
        DividendReport report = analyzer.analyze(TRANSACTIONS, List.of(), AS_OF);

        assertThat(report.byInstrument().get(JNJ).yieldOnCost()).isEmpty();
        assertThat(report.yieldOnCost()).isEmpty();
    }
}
