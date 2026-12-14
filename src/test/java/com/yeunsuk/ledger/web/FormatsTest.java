package com.yeunsuk.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.core.model.Money;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FormatsTest {

    private final Formats fmt = new Formats();

    @Test
    void 원화는_원_단위_달러는_센트까지_반올림한다() {
        assertThat(fmt.money(new Money(new BigDecimal("1234567.5"), "KRW"))).isEqualTo("1,234,568원");
        assertThat(fmt.money(new Money(new BigDecimal("1234.565"), "USD"))).isEqualTo("$1,234.57");
    }

    @Test
    void 손익은_부호를_붙이고_반올림해서_0이면_부호가_없다() {
        assertThat(fmt.signed(new Money(new BigDecimal("10"), "KRW"))).isEqualTo("+10원");
        assertThat(fmt.signed(new Money(new BigDecimal("-10.2"), "USD"))).isEqualTo("-$10.20");
        assertThat(fmt.signed(new Money(new BigDecimal("-0.3"), "KRW"))).isEqualTo("0원");
    }

    @Test
    void 모르는_값은_0이_아니라_줄표로_보여준다() {
        assertThat(fmt.money(Optional.empty())).isEqualTo("—");
        assertThat(fmt.percent(Optional.empty())).isEqualTo("—");
        assertThat(fmt.tone(Optional.empty())).isEmpty();
    }

    @Test
    void 원장_값은_반올림하지_않는다() {
        assertThat(fmt.amount(new BigDecimal("12.3456"), "USD")).isEqualTo("$12.3456");
        assertThat(fmt.amount(new BigDecimal("5"), "USD")).isEqualTo("$5.00");
        assertThat(fmt.quantity(new BigDecimal("0.123456"))).isEqualTo("0.123456");
    }
}
