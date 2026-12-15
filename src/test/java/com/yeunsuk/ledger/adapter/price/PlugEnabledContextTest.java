package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** namuh PLUG 앱키와 시크릿이 있으면 미국 현재가 자동 조회가 켜진다. 실제 서버는 부르지 않는다. */
@SpringBootTest(properties = {"ledger.namuh-plug.api-key=DUMMYKEY", "ledger.namuh-plug.app-secret=DUMMYSECRET"})
class PlugEnabledContextTest {

    @Autowired
    private AutoFillPrices autoFillPrices;

    @Test
    void 앱키와_시크릿이_있으면_미국_종목을_조회한다() {
        assertThat(autoFillPrices.supports(new InstrumentKey(Market.US, "FAKE"))).isTrue();
    }
}
