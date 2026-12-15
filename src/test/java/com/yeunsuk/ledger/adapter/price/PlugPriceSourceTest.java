package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class PlugPriceSourceTest {

    private static final String KEY = "app+key/1=";
    private static final String SECRET = "sec+ret/2=";
    private static final String TOKEN_URL = PlugPriceSource.BASE_URL + "/oauth2/token";
    private static final String PERIOD_URL = PlugPriceSource.BASE_URL + "/gbstock/quote/v1/period";
    private static final InstrumentKey FAKE = new InstrumentKey(Market.US, "FAKE");
    /** 뉴욕 2025-01-07(화) 10:00, 장중 */
    private static final Instant DURING_MARKET = Instant.parse("2025-01-07T15:00:00Z");
    /** 뉴욕 2025-01-07(화) 17:00, 장 마감 뒤 */
    private static final Instant AFTER_CLOSE = Instant.parse("2025-01-07T22:00:00Z");

    private MockRestServiceServer server;
    private MutableClock clock;

    private PlugPriceSource source(Instant now) {
        RestClient.Builder builder = RestClient.builder().uriBuilderFactory(PlugPriceSource.strictEncoding());
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(now);
        return new PlugPriceSource(builder.build(), KEY, SECRET, clock);
    }

    @Test
    void 토큰을_받아_최근_종가를_읽는다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(requestTo(startsWith(TOKEN_URL))).andExpect(method(HttpMethod.POST))
                .andExpect(queryParam("appkey", "app%2Bkey%2F1%3D"))
                .andExpect(queryParam("appsecretkey", "sec%2Bret%2F2%3D"))
                .andExpect(queryParam("grant_type", "client_credentials"))
                .andRespond(json(token("T1")));
        server.expect(requestTo(PERIOD_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer T1"))
                .andExpect(jsonPath("$.Input_0.iem_cd").value("FAKE"))
                .andExpect(jsonPath("$.Input_0.end_dt").value("20250107"))
                .andExpect(jsonPath("$.Input_0.gubun").value("3"))
                .andRespond(json(bars("{\"trade_date\":20250107,\"close_prc\":123.45}",
                        "{\"trade_date\":\"20250106\",\"close_prc\":120}")));

        Optional<PriceQuote> quote = source.latest(FAKE);

        server.verify();
        assertThat(quote).hasValueSatisfying(found -> {
            assertThat(found.date()).isEqualTo(LocalDate.of(2025, 1, 7));
            assertThat(found.price()).isEqualByComparingTo("123.45");
            assertThat(found.source()).isEqualTo(QuoteSource.NAMUH_PLUG);
        });
    }

    @Test
    void 장중에는_오늘_일봉을_건너뛰고_전_영업일_종가를_쓴다() {
        PlugPriceSource source = source(DURING_MARKET);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("T1")));
        server.expect(requestTo(PERIOD_URL)).andRespond(json(bars(
                "{\"trade_date\":\"20250107\",\"close_prc\":123.45}",
                "{\"trade_date\":\"20250106\",\"close_prc\":120.5}")));

        assertThat(source.latest(FAKE)).hasValueSatisfying(found -> {
            assertThat(found.date()).isEqualTo(LocalDate.of(2025, 1, 6));
            assertThat(found.price()).isEqualByComparingTo("120.5");
        });
    }

    @Test
    void 토큰은_만료_전까지_다시_받지_않는다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("T1")));
        server.expect(requestTo(PERIOD_URL)).andExpect(header("Authorization", "Bearer T1")).andRespond(json(bars()));
        server.expect(requestTo(PERIOD_URL)).andExpect(header("Authorization", "Bearer T1")).andRespond(json(bars()));
        source.latest(FAKE);
        clock.now = AFTER_CLOSE.plusSeconds(23 * 3600);
        source.latest(FAKE);
        server.verify();

        server.reset();
        clock.now = AFTER_CLOSE.plusSeconds(86_400);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("T2")));
        server.expect(requestTo(PERIOD_URL)).andExpect(header("Authorization", "Bearer T2")).andRespond(json(bars()));
        source.latest(FAKE);
        server.verify();
    }

    @Test
    void 토큰이_거부되면_한_번만_다시_받는다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("OLD")));
        server.expect(requestTo(PERIOD_URL)).andRespond(withUnauthorizedRequest());
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("NEW")));
        server.expect(requestTo(PERIOD_URL)).andExpect(header("Authorization", "Bearer NEW"))
                .andRespond(json(bars("{\"trade_date\":\"20250107\",\"close_prc\":10}")));

        assertThat(source.latest(FAKE)).isPresent();
        server.verify();

        server.reset();
        clock.now = AFTER_CLOSE.plusSeconds(60);
        server.expect(requestTo(PERIOD_URL)).andRespond(withUnauthorizedRequest());
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("NEWER")));
        server.expect(requestTo(PERIOD_URL)).andRespond(withUnauthorizedRequest());
        assertThatThrownBy(() -> source.latest(FAKE)).isInstanceOf(QuoteFetchException.class)
                .hasMessageContaining("401");
        server.verify();
    }

    @Test
    void 일봉이_없으면_빈_값이다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("T1")));
        server.expect(requestTo(PERIOD_URL)).andRespond(json("{\"rsp_cd\":\"X\",\"rsp_msg\":\"조회 내역이 없습니다\"}"));

        assertThat(source.latest(FAKE)).isEmpty();
    }

    @Test
    void 실패는_키와_시크릿을_드러내지_않는다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error_code\":\"IGW40031\",\"error_description\":\"app+key/1= invalid\"}"));
        assertThatThrownBy(() -> source.latest(FAKE)).isInstanceOf(QuoteFetchException.class)
                .hasMessageContaining("403").hasMessageNotContaining("app+key").hasMessageNotContaining("sec+ret")
                .hasNoCause();

        server.reset();
        server.expect(requestTo(startsWith(TOKEN_URL))).andRespond(json(token("T1")));
        server.expect(requestTo(PERIOD_URL)).andRespond(withTooManyRequests());
        assertThatThrownBy(() -> source.latest(FAKE)).isInstanceOf(QuoteFetchException.class)
                .hasMessageContaining("한도");
    }

    @Test
    void 국내_종목은_지원하지_않는다() {
        PlugPriceSource source = source(AFTER_CLOSE);
        server.expect(never(), requestTo(startsWith(PlugPriceSource.BASE_URL)));
        assertThat(source.supports(Market.KR)).isFalse();
        assertThatThrownBy(() -> source.latest(new InstrumentKey(Market.KR, "000010")))
                .isInstanceOf(QuoteFetchException.class);
        server.verify();
    }

    private static String token(String value) {
        return "{\"access_token\":\"" + value + "\",\"token_type\":\"Bearer\",\"expires_in\":86400}";
    }

    private static String bars(String... bars) {
        return "{\"rsp_cd\":\"00000\",\"rsp_msg\":\"조회가 완료되었습니다\",\"Output_0\":{\"iem_cd\":\"FAKE\"},"
                + "\"Output_1\":[" + String.join(",", bars) + "]}";
    }

    private static ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
