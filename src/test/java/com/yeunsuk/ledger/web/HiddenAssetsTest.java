package com.yeunsuk.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yeunsuk.ledger.adapter.persistence.DataView;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/** "내 자산 가리기": 평소에는 샘플 DB, 보이기를 누른 세션만 실제 DB. */
@SpringBootTest(properties = "ledger.hide-assets=true")
@AutoConfigureMockMvc
class HiddenAssetsTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TransactionRepository transactions;

    @AfterEach
    void clearView() {
        DataView.clear();
    }

    @Test
    void 처음에는_샘플_데이터를_보여주고_실제_DB는_건드리지_않는다() throws Exception {
        MockHttpSession session = new MockHttpSession();

        assertThat(page("/holdings", session)).contains("샘플 데이터 표시 중", "VOO", "SCHD", "005930");
        assertThat(page("/settings", session)).contains("내 자산 보기");
        assertThat(transactions.findAll()).isEmpty(); // DataView를 정하지 않은 스레드는 실제 DB를 본다
    }

    @Test
    void 샘플을_보는_중에는_변경을_막는다() throws Exception {
        mvc.perform(post("/transactions").session(new MockHttpSession()).param("tradeDate", "2025-01-02")
                        .param("type", "BUY").param("symbol", "FAKE").param("market", "US").param("quantity", "1")
                        .param("price", "1").param("amount", "1").param("fxRate", "1300"))
                .andExpect(redirectedUrl("/settings"));

        assertThat(transactions.findAll()).isEmpty();
    }

    @Test
    void 내_자산_보기를_누른_세션만_실제_자산을_보고_가리면_다시_샘플이다() throws Exception {
        MockHttpSession shown = new MockHttpSession();
        mvc.perform(post("/assets/show").session(shown)).andExpect(redirectedUrl("/"));

        assertThat(page("/holdings", shown)).contains("내 자산 표시 중").doesNotContain("VOO");
        assertThat(page("/holdings", new MockHttpSession())).contains("VOO"); // 다른 브라우저는 그대로 가려진다

        mvc.perform(post("/assets/hide").session(shown)).andExpect(redirectedUrl("/"));
        assertThat(page("/holdings", shown)).contains("샘플 데이터 표시 중", "VOO");
    }

    @Test
    void 삼십분이_지나면_다시_가린다() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-16T00:00:00Z"));
        HiddenAssets hiddenAssets = new HiddenAssets(true, clock);
        MockHttpSession session = new MockHttpSession();
        hiddenAssets.show(session);

        clock.now = clock.now.plus(HiddenAssets.SHOW_FOR).minusSeconds(1);
        assertThat(viewOf(hiddenAssets, session).demo()).isFalse();
        assertThat(viewOf(hiddenAssets, session).shownUntil()).isEqualTo("09:30"); // 서울 시각

        clock.now = clock.now.plusSeconds(1);
        assertThat(viewOf(hiddenAssets, session).demo()).isTrue();
        assertThat(DataView.isDemo()).isTrue();
    }

    private static HiddenAssets.View viewOf(HiddenAssets hiddenAssets, MockHttpSession session) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setSession(session);
        hiddenAssets.preHandle(request, new MockHttpServletResponse(), new Object());
        return (HiddenAssets.View) request.getAttribute(HiddenAssets.VIEW);
    }

    private String page(String path, MockHttpSession session) throws Exception {
        return mvc.perform(get(path).session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Asia/Seoul");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
