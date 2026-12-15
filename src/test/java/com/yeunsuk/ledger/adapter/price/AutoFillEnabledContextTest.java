package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.port.FxRateSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 인증키가 있으면 앱이 뜨고 환율·국내 현재가 자동 조회가 켜진다. 실제 서버는 부르지 않는다. */
@SpringBootTest(properties = {"ledger.ecos.api-key=DUMMYKEY", "ledger.data-go-kr.api-key=DUMMYKEY"})
class AutoFillEnabledContextTest {

    @Autowired
    private FxRateSource source;

    @Autowired
    private AutoFillFxRates autoFill;

    @Autowired
    private AutoFillPrices autoFillPrices;

    @Test
    void 인증키가_있으면_자동_조회가_켜진다() {
        assertThat(source).isInstanceOf(EcosFxRateSource.class);
        assertThat(autoFill.enabled()).isTrue();
        assertThat(autoFillPrices.supports(new InstrumentKey(Market.KR, "000010"))).isTrue();
        assertThat(autoFillPrices.supports(new InstrumentKey(Market.US, "FAKE"))).isFalse();
    }
}
