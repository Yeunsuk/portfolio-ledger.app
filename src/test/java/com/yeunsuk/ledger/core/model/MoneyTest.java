package com.yeunsuk.ledger.core.model;

import static com.yeunsuk.ledger.core.TestTransactions.dec;
import static com.yeunsuk.ledger.core.TestTransactions.krw;
import static com.yeunsuk.ledger.core.TestTransactions.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void 부동소수_오차_없이_더한다() {
        assertThat(usd("0.1").plus(usd("0.2"))).isEqualTo(usd("0.3"));
    }

    @Test
    void 소수_자릿수가_달라도_같은_금액이면_같다() {
        assertThat(usd("1.50")).isEqualTo(usd("1.5")).hasSameHashCodeAs(usd("1.5"));
        assertThat(krw("1000")).hasToString("1000 KRW");
    }

    @Test
    void 통화가_다르면_더하거나_빼거나_비율을_구할_수_없다() {
        assertThatIllegalArgumentException().isThrownBy(() -> krw("1").plus(usd("1")));
        assertThatIllegalArgumentException().isThrownBy(() -> krw("1").minus(usd("1")));
        assertThatIllegalArgumentException().isThrownBy(() -> krw("1").ratioTo(usd("1")));
    }

    @Test
    void 환율로_원화_환산한다() {
        assertThat(usd("10.5").toKrw(dec("1300"))).isEqualTo(krw("13650"));
    }
}
