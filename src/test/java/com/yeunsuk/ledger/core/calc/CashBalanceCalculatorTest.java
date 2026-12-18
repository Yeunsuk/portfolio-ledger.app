package com.yeunsuk.ledger.core.calc;

import static com.yeunsuk.ledger.core.TestTransactions.JNJ;
import static com.yeunsuk.ledger.core.TestTransactions.MAIN;
import static com.yeunsuk.ledger.core.TestTransactions.SAMSUNG;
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

import com.yeunsuk.ledger.core.model.CashBalance;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 나무 파일의 "거래후예수금" 규칙을 지어낸 금액으로 손으로 계산했다. */
class CashBalanceCalculatorTest {

    private static final LocalDate END = LocalDate.parse("2023-12-31");

    private static final List<CashFlow> FLOWS = List.of(
            flow(1, "2023-01-02", CashFlowType.DEPOSIT, "1000000", "0", "0"),
            // 원화 870,000원으로 $600.50를 산다
            flow(2, "2023-01-10", CashFlowType.EXCHANGE, "870000", "0", "600.50"),
            // 원화 이용료는 세후 금액이 들어온다: 900 − 130 = 770
            flow(3, "2023-01-16", CashFlowType.INTEREST, "900", "130", "0"),
            // 달러 이용료는 세전 달러가 들어오고 원화 세금은 예수금에서 빠지지 않는다
            flow(4, "2023-02-13", CashFlowType.INTEREST, "90", "10", "0.05"));

    private static final List<Transaction> TRANSACTIONS = List.of(
            // 70,000 + 수수료 15
            buy(1, MAIN, "2023-01-09", SAMSUNG, "1", "70000", "70000", "15", "1"),
            // 600 + 수수료 0.50
            buy(2, MAIN, "2023-01-11", JNJ, "10", "60", "600", "0.50", "1450"),
            dividend(3, MAIN, "2023-01-24", JNJ, "4.10", "0", "1450"),
            // 5,000 − 세금 770
            dividend(4, MAIN, "2023-02-22", SAMSUNG, "5000", "770", "1"),
            // 주식배당 세금 출금과 환급
            tx(5, MAIN, "2023-03-01", TransactionType.TAX_ADJUST, JNJ, "0", "0", "0", "0", "0.03", "1450"),
            tx(6, MAIN, "2023-03-02", TransactionType.TAX_ADJUST, JNJ, "0", "0", "0", "0", "-0.02", "1450"),
            sell(7, MAIN, "2023-03-03", SAMSUNG, "1", "120000", "120000", "20", "300", "1"),
            split(8, MAIN, "2023-03-04", JNJ, "10", "1450"),
            // 다른 계좌, 다음 해
            dividend(9, SECOND, "2023-03-05", SAMSUNG, "500", "0", "1"),
            dividend(10, MAIN, "2024-01-05", JNJ, "100", "0", "1450"));

    private final CashBalanceCalculator calculator = new CashBalanceCalculator();

    @Test
    void 입금_환전_매수_배당_이용료_세금으로_예수금을_계산한다() {
        CashBalance balance = calculator.balance(TRANSACTIONS, FLOWS, MAIN.id(), END);

        // 1,000,000 − 870,000 − 70,015 + 770 + 4,230 + (120,000 − 20 − 300)
        assertThat(balance.krw()).isEqualTo(krw("184665"));
        // 600.50 − 600.50 + 4.10 − 0.03 + 0.02 + 0.05
        assertThat(balance.usd()).isEqualTo(usd("4.14"));
    }

    @Test
    void 기준일과_계좌로_거른다() {
        assertThat(calculator.balance(TRANSACTIONS, FLOWS, MAIN.id(), LocalDate.parse("2023-01-10")))
                .isEqualTo(new CashBalance(krw("59985"), usd("600.50")));
        assertThat(calculator.balance(TRANSACTIONS, FLOWS, SECOND.id(), END)).isEqualTo(
                new CashBalance(krw("500"), usd("0")));
        assertThat(calculator.balance(TRANSACTIONS, FLOWS, END).krw()).isEqualTo(krw("185165"));
    }

    @Test
    void 달러는_현재_환율로_원화에_더한다() {
        CashBalance balance = new CashBalance(krw("184665"), usd("4.14"));

        assertThat(balance.totalKrw(Optional.of(dec("1400")))).contains(krw("190461"));
        assertThat(balance.totalKrw(Optional.empty())).isEmpty();
        assertThat(new CashBalance(krw("100"), usd("0")).totalKrw(Optional.empty())).contains(krw("100"));
    }

    private static CashFlow flow(long id, String date, CashFlowType type, String krw, String tax, String usd) {
        return new CashFlow(id, MAIN.id(), LocalDate.parse(date), type, dec(krw), dec(tax), dec(usd), "flow-" + id);
    }
}
