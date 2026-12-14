package com.yeunsuk.ledger.core.model;

import static com.yeunsuk.ledger.core.TestTransactions.JNJ;
import static com.yeunsuk.ledger.core.TestTransactions.MAIN;
import static com.yeunsuk.ledger.core.TestTransactions.SAMSUNG;
import static com.yeunsuk.ledger.core.TestTransactions.buy;
import static com.yeunsuk.ledger.core.TestTransactions.tx;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TransactionTest {

    @Test
    void 국내_종목코드_앞자리_0을_보존한다() {
        assertThat(buy(1, MAIN, "2025-01-02", SAMSUNG, "1", "100", "100", "0", "1").symbol()).isEqualTo("005930");
    }

    @Test
    void 국내_거래의_환율은_1이어야_한다() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> buy(1, MAIN, "2025-01-02", SAMSUNG, "1", "100", "100", "0", "1300"));
    }

    @Test
    void 매수와_매도_수량은_양수여야_한다() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> buy(1, MAIN, "2025-01-02", JNJ, "0", "100", "100", "0", "1300"));
    }

    @Test
    void 계산_규칙이_쓰지_않는_매수_세금과_배당_수수료는_조용히_버리지_않고_거부한다() {
        assertThatIllegalArgumentException().isThrownBy(() -> tx(1, MAIN, "2025-01-02", TransactionType.BUY,
                JNJ, "1", "100", "100", "0", "1", "1300"));
        assertThatIllegalArgumentException().isThrownBy(() -> tx(1, MAIN, "2025-01-02", TransactionType.DIVIDEND,
                JNJ, "0", "0", "100", "1", "15", "1300"));
    }

    @ParameterizedTest(name = "{0} 수량={1} 금액={2} 수수료={3} 세금={4}")
    @CsvSource({
            "TRANSFER_IN,  0, 100, 0,  0",
            "TRANSFER_IN,  1, 100, 0,  1",
            "TRANSFER_OUT, 0, 0,   0,  0",
            "TRANSFER_OUT, 1, 0,   1,  0",
            "TRANSFER_OUT, 1, 0,   0,  1",
            "FEE,          0, 100, 0,  0",
            "FEE,          0, 100, 1,  0",
            "FEE,          0, 0,   -1, 0",
            "FEE,          0, 0,   1,  1",
            "TAX_ADJUST,   0, 0,   0,  0",
            "TAX_ADJUST,   0, 100, 0,  1",
            "TAX_ADJUST,   0, 0,   1,  1"})
    void 입출고와_비용_거래에_계산되지_않을_값이_있으면_거부한다(
            TransactionType type, String quantity, String amount, String fee, String tax) {
        assertThatIllegalArgumentException().isThrownBy(
                () -> tx(1, MAIN, "2025-01-02", type, JNJ, quantity, "0", amount, fee, tax, "1300"));
    }
}
