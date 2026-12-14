package com.yeunsuk.ledger.core.calc;

import static com.yeunsuk.ledger.core.TestTransactions.JNJ;
import static com.yeunsuk.ledger.core.TestTransactions.MAIN;
import static com.yeunsuk.ledger.core.TestTransactions.SAMSUNG;
import static com.yeunsuk.ledger.core.TestTransactions.SCHD;
import static com.yeunsuk.ledger.core.TestTransactions.SECOND;
import static com.yeunsuk.ledger.core.TestTransactions.buy;
import static com.yeunsuk.ledger.core.TestTransactions.dec;
import static com.yeunsuk.ledger.core.TestTransactions.dividend;
import static com.yeunsuk.ledger.core.TestTransactions.krw;
import static com.yeunsuk.ledger.core.TestTransactions.sell;
import static com.yeunsuk.ledger.core.TestTransactions.split;
import static com.yeunsuk.ledger.core.TestTransactions.tx;
import static com.yeunsuk.ledger.core.TestTransactions.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yeunsuk.ledger.core.model.LedgerException;
import com.yeunsuk.ledger.core.model.MarketSnapshot;
import com.yeunsuk.ledger.core.model.Portfolio;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.ProfitSummary;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** DESIGN.md 6장 골든 케이스. 기대값은 모두 손으로 계산했고 계산 과정을 주석에 남긴다. */
class PortfolioCalculatorTest {

    // 매수 70만+100, 80만+100 → 원가 1,500,200 / 20주. 5주(1/4) 매도 → 375,050 차감
    private static final List<Transaction> SAMSUNG_TRADES = List.of(
            buy(1, MAIN, "2025-01-02", SAMSUNG, "10", "70000", "700000", "100", "1"),
            buy(2, MAIN, "2025-02-03", SAMSUNG, "10", "80000", "800000", "100", "1"),
            sell(3, MAIN, "2025-03-04", SAMSUNG, "5", "90000", "450000", "50", "810", "1"));

    // 매수 $501 × 1300 = 651,300원, $601 × 1400 = 841,400원 → $1,102 / 1,492,700원 / 20주
    // 5주(1/4) 매도 → $275.5, 373,175원 차감
    private static final List<Transaction> JNJ_TRADES = List.of(
            buy(11, MAIN, "2025-01-02", JNJ, "10", "50", "500", "1", "1300"),
            buy(12, MAIN, "2025-02-03", JNJ, "10", "60", "600", "1", "1400"),
            sell(13, MAIN, "2025-03-04", JNJ, "5", "70", "350", "1", "0.5", "1350"));

    private static final MarketSnapshot MARKET = new MarketSnapshot(
            Map.of(SAMSUNG, dec("85000"), JNJ, dec("65")), Map.of("USD", dec("1450")));

    private final PortfolioCalculator calculator = new PortfolioCalculator();

    @Test
    void 국내_종목_매수_2회_후_일부_매도() {
        Position position = only(SAMSUNG_TRADES, MARKET);

        assertThat(position.holding().quantity()).isEqualByComparingTo("15");
        assertThat(position.holding().averagePrice()).contains(krw("75010"));
        assertThat(position.holding().cost()).isEqualTo(krw("1125150"));
        assertThat(position.holding().costKrw()).isEqualTo(krw("1125150"));
        // 450,000 − 50 − 810 − 375,050
        assertThat(position.krw().realized()).isEqualTo(krw("74090"));
        // 15 × 85,000 − 1,125,150
        assertThat(position.krw().unrealized()).contains(krw("149850"));
        assertThat(position.krw().investedPrincipal()).isEqualTo(krw("1500200"));
        assertThat(position.krw()).isEqualTo(position.local());
        assertThat(position.unrealizedBreakdown().orElseThrow().fxGain()).isEqualTo(krw("0"));
        assertThat(position.realizedBreakdown().fxGain()).isEqualTo(krw("0"));
    }

    @Test
    void 미국_종목_일부_매도_시_두_원가를_같은_비율로_차감한다() {
        Position position = only(JNJ_TRADES, MARKET);

        assertThat(position.holding().quantity()).isEqualByComparingTo("15");
        assertThat(position.holding().cost()).isEqualTo(usd("826.5"));
        assertThat(position.holding().costKrw()).isEqualTo(krw("1119525"));
        assertThat(position.holding().averagePrice()).contains(usd("55.1"));
        // 1,492,700 ÷ 1,102. 일부 매도해도 매수 당시 평균 환율은 그대로다
        assertThat(rounded(position.holding().averageFxRate().orElseThrow(), 4)).isEqualByComparingTo("1354.5372");
    }

    @Test
    void 미국_종목_일부_매도의_실현손익을_달러와_원화로_계산한다() {
        Position position = only(JNJ_TRADES, MARKET);

        // 350 − 1 − 0.5 − 275.5
        assertThat(position.local().realized()).isEqualTo(usd("73"));
        // 348.5 × 1350 − 373,175
        assertThat(position.krw().realized()).isEqualTo(krw("97300"));
        // 주가 73 × 1350, 환차 275.5 × 1350 − 373,175
        assertThat(position.realizedBreakdown().priceGain()).isEqualTo(krw("98550"));
        assertThat(position.realizedBreakdown().fxGain()).isEqualTo(krw("-1250"));
        assertThat(position.realizedBreakdown().total()).isEqualTo(position.krw().realized());
    }

    @Test
    void 미국_종목_평가손익을_주가_손익과_환차손익으로_나눈다() {
        Position position = only(JNJ_TRADES, MARKET);

        // 15 × 65 = 975달러
        assertThat(position.local().marketValue()).contains(usd("975"));
        assertThat(position.local().unrealized()).contains(usd("148.5"));
        // 975 × 1450 − 1,119,525
        assertThat(position.krw().unrealized()).contains(krw("294225"));
        // 주가 148.5 × 1450, 환차 826.5 × 1450 − 1,119,525
        assertThat(position.unrealizedBreakdown().orElseThrow().priceGain()).isEqualTo(krw("215325"));
        assertThat(position.unrealizedBreakdown().orElseThrow().fxGain()).isEqualTo(krw("78900"));
        assertThat(position.unrealizedBreakdown().orElseThrow().total()).isEqualTo(position.krw().unrealized().orElseThrow());
    }

    @Test
    void 주가가_그대로이고_환율만_오르면_손익은_전부_환차손익이다() {
        Position position = only(
                List.of(buy(1, MAIN, "2025-01-02", JNJ, "10", "100", "1000", "0", "1300")),
                new MarketSnapshot(Map.of(JNJ, dec("100")), Map.of("USD", dec("1400"))));

        assertThat(position.local().unrealized()).contains(usd("0"));
        assertThat(position.krw().unrealized()).contains(krw("100000"));
        assertThat(position.unrealizedBreakdown().orElseThrow().priceGain()).isEqualTo(krw("0"));
        assertThat(position.unrealizedBreakdown().orElseThrow().fxGain()).isEqualTo(krw("100000"));
    }

    @Test
    void 국내와_미국_종목이_섞이면_원화로_합산한다() {
        Portfolio portfolio = calculate(mixedTrades(), MARKET);
        ProfitSummary total = portfolio.total();

        // 1,275,000 + 1,413,750
        assertThat(total.marketValue()).contains(krw("2688750"));
        // 1,125,150 + 1,119,525
        assertThat(total.remainingCost()).isEqualTo(krw("2244675"));
        // 149,850 + 294,225
        assertThat(total.unrealized()).contains(krw("444075"));
        // 74,090 + 97,300
        assertThat(total.realized()).isEqualTo(krw("171390"));
        // (5,000 − 770) + (10 − 1.5) × 1380
        assertThat(total.netDividend()).isEqualTo(krw("15960"));
        assertThat(total.totalProfit()).contains(krw("631425"));
        // 1,500,200 + 1,492,700. 매도로 차감된 원가도 포함
        assertThat(total.investedPrincipal()).isEqualTo(krw("2992900"));
        // 631,425 ÷ 2,992,900
        assertThat(rounded(total.returnRate().orElseThrow(), 6)).isEqualByComparingTo("0.210974");
    }

    @Test
    void 입력_순서와_상관없이_거래일_순으로_계산한다() {
        List<Transaction> reversed = new ArrayList<>(mixedTrades()).reversed();

        assertThat(calculate(reversed, MARKET)).isEqualTo(calculate(mixedTrades(), MARKET));
    }

    @Test
    void 액면분할은_수량만_늘리고_원가는_그대로_둔다() {
        Position position = only(List.of(
                buy(1, MAIN, "2025-01-02", SCHD, "10", "75", "750", "0", "1300"),
                split(2, MAIN, "2025-02-03", SCHD, "20", "1400")), schdAt("25"));

        assertThat(position.holding().quantity()).isEqualByComparingTo("30");
        assertThat(position.holding().cost()).isEqualTo(usd("750"));
        assertThat(position.holding().costKrw()).isEqualTo(krw("975000"));
        assertThat(position.holding().averagePrice()).contains(usd("25"));
        assertThat(position.local().unrealized()).contains(usd("0"));
    }

    @Test
    void 액면병합은_음수_수량으로_처리한다() {
        Position position = only(List.of(
                buy(1, MAIN, "2025-01-02", SCHD, "30", "25", "750", "0", "1300"),
                split(2, MAIN, "2025-02-03", SCHD, "-27", "1400")), schdAt("250"));

        assertThat(position.holding().quantity()).isEqualByComparingTo("3");
        assertThat(position.holding().averagePrice()).contains(usd("250"));
    }

    @Test
    void 계좌가_둘이면_평균단가를_계좌별로_계산하고_전체를_합산한다() {
        Portfolio portfolio = calculator.calculate(List.of(MAIN, SECOND), List.of(
                buy(1, MAIN, "2025-01-02", SAMSUNG, "10", "10000", "100000", "0", "1"),
                buy(2, SECOND, "2025-01-02", SAMSUNG, "10", "20000", "200000", "0", "1"),
                sell(3, MAIN, "2025-02-03", SAMSUNG, "5", "15000", "75000", "0", "0", "1")),
                new MarketSnapshot(Map.of(SAMSUNG, dec("20000")), Map.of()));

        ProfitSummary main = portfolio.accounts().get(0).total();
        ProfitSummary second = portfolio.accounts().get(1).total();
        // 계좌를 섞으면 평균단가 15,000원이라 실현손익이 0이 된다
        assertThat(main.realized()).isEqualTo(krw("25000"));
        assertThat(main.unrealized()).contains(krw("50000"));
        assertThat(second.totalProfit()).contains(krw("0"));
        assertThat(portfolio.total().marketValue()).contains(krw("300000"));
        assertThat(portfolio.total().totalProfit()).contains(krw("75000"));
        assertThat(portfolio.total().investedPrincipal()).isEqualTo(krw("300000"));
    }

    @Test
    void 나누어떨어지지_않는_평균단가도_전량_매도하면_원가가_정확히_0이_된다() {
        Position position = only(List.of(
                buy(1, MAIN, "2025-01-02", JNJ, "3", "33.33", "100", "0", "1300"),
                sell(2, MAIN, "2025-02-03", JNJ, "1", "40", "40", "0", "0", "1300"),
                sell(3, MAIN, "2025-02-04", JNJ, "1", "40", "40", "0", "0", "1300"),
                sell(4, MAIN, "2025-02-05", JNJ, "1", "40", "40", "0", "0", "1300")),
                new MarketSnapshot(Map.of(), Map.of())); // 보유분이 없으면 시세·환율도 필요 없다

        assertThat(position.holding().quantity()).isEqualByComparingTo("0");
        assertThat(position.holding().cost()).isEqualTo(usd("0"));
        assertThat(position.holding().costKrw()).isEqualTo(krw("0"));
        assertThat(position.holding().averagePrice()).isEmpty();
        assertThat(position.local().realized()).isEqualTo(usd("20"));
        assertThat(position.krw().realized()).isEqualTo(krw("26000"));
        assertThat(position.krw().investedPrincipal()).isEqualTo(krw("130000"));
    }

    @Test
    void 거래가_없으면_합계는_0원이고_수익률은_없다() {
        ProfitSummary total = calculate(List.of(), MARKET).total();

        assertThat(total.totalProfit()).contains(krw("0"));
        assertThat(total.returnRate()).isEmpty();
    }

    @Test
    void 보유수량보다_많이_팔면_거부한다() {
        assertThatThrownBy(() -> calculate(List.of(
                buy(1, MAIN, "2025-01-02", SAMSUNG, "1", "100", "100", "0", "1"),
                sell(2, MAIN, "2025-01-03", SAMSUNG, "2", "100", "200", "0", "0", "1")), MARKET))
                .isInstanceOfSatisfying(LedgerException.class, e -> assertThat(e.transaction().id()).isEqualTo(2));
    }

    @Test
    void 환율만_없으면_달러_평가액은_알고_원화_평가액은_모른다() {
        Position position = only(JNJ_TRADES, new MarketSnapshot(Map.of(JNJ, dec("65")), Map.of()));

        assertThat(position.local().unrealized()).contains(usd("148.5"));
        assertThat(position.krw().marketValue()).isEmpty();
        assertThat(position.unrealizedBreakdown()).isEmpty();
    }

    @Test
    void 시세가_없는_종목이_있으면_합계를_0으로_채우지_않고_모른다고_한다() {
        ProfitSummary total = calculate(mixedTrades(),
                new MarketSnapshot(Map.of(SAMSUNG, dec("85000")), Map.of("USD", dec("1450")))).total();

        assertThat(total.marketValue()).isEmpty();
        assertThat(total.totalProfit()).isEmpty();
        assertThat(total.returnRate()).isEmpty();
        // 시세와 상관없는 값은 그대로 계산한다
        assertThat(total.realized()).isEqualTo(krw("171390"));
        assertThat(total.investedPrincipal()).isEqualTo(krw("2992900"));
    }

    @Test
    void 목록에_없는_계좌의_거래는_거부한다() {
        assertThatIllegalArgumentException().isThrownBy(() -> calculate(List.of(
                buy(1, SECOND, "2025-01-02", SAMSUNG, "1", "100", "100", "0", "1")), MARKET));
    }

    @Test
    void 입고는_원래_취득_원가와_환율로_매수처럼_쌓는다() {
        Position position = only(List.of(
                buy(1, MAIN, "2025-01-02", JNJ, "10", "50", "500", "0", "1300"),
                tx(2, MAIN, "2025-02-03", TransactionType.TRANSFER_IN, JNJ, "10", "60", "600", "1", "0", "1200")),
                MARKET);

        assertThat(position.holding().quantity()).isEqualByComparingTo("20");
        // 500 + 601
        assertThat(position.holding().cost()).isEqualTo(usd("1101"));
        // 650,000 + 601 × 1200
        assertThat(position.holding().costKrw()).isEqualTo(krw("1371200"));
        assertThat(position.krw().investedPrincipal()).isEqualTo(krw("1371200"));
        assertThat(position.krw().realized()).isEqualTo(krw("0"));
    }

    @Test
    void 출고는_원가만_비율대로_줄이고_실현손익과_순투입원금에는_넣지_않는다() {
        List<Transaction> trades = new ArrayList<>(JNJ_TRADES);
        // 남은 15주 중 5주(1/3) 출고. amount는 계산에 쓰지 않는다
        trades.add(tx(14, MAIN, "2025-04-01", TransactionType.TRANSFER_OUT, JNJ, "5", "0", "999", "0", "0", "1500"));
        Position position = only(trades, MARKET);

        assertThat(position.holding().quantity()).isEqualByComparingTo("10");
        // 826.5 × 2/3, 1,119,525 × 2/3
        assertThat(position.holding().cost()).isEqualTo(usd("551"));
        assertThat(position.holding().costKrw()).isEqualTo(krw("746350"));
        // 출고 전과 같다
        assertThat(position.krw().realized()).isEqualTo(krw("97300"));
        // 746,350 + 매도로 차감된 373,175
        assertThat(position.krw().investedPrincipal()).isEqualTo(krw("1119525"));
    }

    @Test
    void 계좌_사이에_종목을_옮겨도_전체_합계는_그대로다() {
        Transaction bought = buy(1, MAIN, "2025-01-02", JNJ, "10", "50", "500", "0", "1300");
        ProfitSummary before = calculate(List.of(bought), MARKET).total();

        Portfolio moved = calculator.calculate(List.of(MAIN, SECOND), List.of(bought,
                tx(2, MAIN, "2025-02-03", TransactionType.TRANSFER_OUT, JNJ, "4", "50", "200", "0", "0", "1300"),
                tx(3, SECOND, "2025-02-03", TransactionType.TRANSFER_IN, JNJ, "4", "50", "200", "0", "0", "1300")),
                MARKET);

        assertThat(moved.total()).isEqualTo(before);
        // 200 × 1300
        assertThat(moved.accounts().get(1).total().remainingCost()).isEqualTo(krw("260000"));
    }

    @Test
    void 보유수량보다_많이_출고하면_거부한다() {
        assertThatIllegalArgumentException().isThrownBy(() -> calculate(List.of(
                tx(1, MAIN, "2025-01-02", TransactionType.TRANSFER_OUT, SAMSUNG, "1", "0", "0", "0", "0", "1")),
                MARKET));
    }

    @Test
    void 수수료와_세금_조정은_거래일_환율로_실현손익에서_차감한다() {
        List<Transaction> trades = new ArrayList<>(JNJ_TRADES);
        trades.add(tx(14, MAIN, "2025-04-01", TransactionType.FEE, JNJ, "0", "0", "0", "2", "0", "1400"));
        trades.add(tx(15, MAIN, "2025-04-02", TransactionType.TAX_ADJUST, JNJ, "0", "0", "0", "0", "3", "1500"));
        trades.add(tx(16, MAIN, "2025-04-03", TransactionType.TAX_ADJUST, JNJ, "0", "0", "0", "0", "-1", "1450"));
        Position position = only(trades, MARKET);

        // 73 − 2 − 3 + 1(환급)
        assertThat(position.local().realized()).isEqualTo(usd("69"));
        // 97,300 − 2,800 − 4,500 + 1,450
        assertThat(position.krw().realized()).isEqualTo(krw("91450"));
        // 98,550 − 5,850. 환차손익은 그대로
        assertThat(position.realizedBreakdown().priceGain()).isEqualTo(krw("92700"));
        assertThat(position.realizedBreakdown().fxGain()).isEqualTo(krw("-1250"));
        assertThat(position.krw().investedPrincipal()).isEqualTo(krw("1492700"));
        assertThat(position.holding().cost()).isEqualTo(usd("826.5"));
    }

    private static List<Transaction> mixedTrades() {
        List<Transaction> all = new ArrayList<>(SAMSUNG_TRADES);
        all.addAll(JNJ_TRADES);
        all.add(dividend(21, MAIN, "2025-04-01", SAMSUNG, "5000", "770", "1"));
        all.add(dividend(22, MAIN, "2025-04-02", JNJ, "10", "1.5", "1380"));
        return all;
    }

    private static MarketSnapshot schdAt(String price) {
        return new MarketSnapshot(Map.of(SCHD, dec(price)), Map.of("USD", dec("1400")));
    }

    private Portfolio calculate(List<Transaction> transactions, MarketSnapshot market) {
        return calculator.calculate(List.of(MAIN), transactions, market);
    }

    private Position only(List<Transaction> transactions, MarketSnapshot market) {
        List<Position> positions = calculate(transactions, market).accounts().getFirst().positions();
        assertThat(positions).hasSize(1);
        return positions.getFirst();
    }

    private static BigDecimal rounded(BigDecimal value, int scale) {
        return value.setScale(scale, RoundingMode.HALF_UP);
    }
}
