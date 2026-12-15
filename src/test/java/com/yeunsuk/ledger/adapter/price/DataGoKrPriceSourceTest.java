package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class DataGoKrPriceSourceTest {

    /** 실제 키처럼 +, /, = 가 들어 있다 */
    private static final String KEY = "ab+cd/ef==";
    private static final InstrumentKey FAKE = new InstrumentKey(Market.KR, "000010");

    private MockRestServiceServer server;

    private DataGoKrPriceSource source(String key) {
        RestClient.Builder builder = RestClient.builder().uriBuilderFactory(DataGoKrPriceSource.strictEncoding());
        server = MockRestServiceServer.bindTo(builder).build();
        return new DataGoKrPriceSource(builder.build(), key);
    }

    @Test
    void 최근_종가를_읽고_키는_빠짐없이_인코딩해_보낸다() {
        DataGoKrPriceSource source = source(KEY);
        server.expect(requestTo(startsWith(DataGoKrPriceSource.BASE_URL + "/getStockPriceInfo_V2?serviceKey=ab%2Bcd%2Fef%3D%3D&")))
                .andExpect(queryParam("srtnCd", "000010"))
                .andRespond(json("""
                        {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                        "body":{"numOfRows":1,"pageNo":1,"totalCount":5,"items":{"item":[
                        {"basDt":"20250106","srtnCd":"000010","isinCd":"KR0000000010","itmsNm":"가짜전자","clpr":"12300"}]}}}}
                        """));

        Optional<PriceQuote> quote = source.latest(FAKE);

        server.verify();
        assertThat(quote).hasValueSatisfying(found -> {
            assertThat(found.date()).isEqualTo(LocalDate.of(2025, 1, 6));
            assertThat(found.price()).isEqualByComparingTo("12300");
            assertThat(found.source()).isEqualTo(QuoteSource.DATA_GO_KR);
        });
    }

    @Test
    void 포털이_보여준_인코딩된_키도_받는다() {
        DataGoKrPriceSource source = source("ab%2Bcd%2Fef%3D%3D");
        server.expect(requestTo(startsWith(DataGoKrPriceSource.BASE_URL + "/getStockPriceInfo_V2?serviceKey=ab%2Bcd%2Fef%3D%3D&")))
                .andRespond(json(empty()));

        assertThat(source.latest(FAKE)).isEmpty();
        server.verify();
    }

    @Test
    void 없는_종목은_빈_값이다() {
        DataGoKrPriceSource source = source(KEY);
        server.expect(requestTo(startsWith(DataGoKrPriceSource.BASE_URL))).andRespond(json(empty()));

        assertThat(source.latest(FAKE)).isEmpty();
    }

    @Test
    void 키_오류와_서버_오류는_키를_드러내지_않고_실패한다() {
        DataGoKrPriceSource source = source(KEY);
        server.expect(requestTo(startsWith(DataGoKrPriceSource.BASE_URL))).andRespond(json("""
                {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"SERVICE_KEY_IS_NOT_REGISTERED_ERROR",
                "returnAuthMsg":"등록되지 않은 서비스키","returnReasonCode":"30"}}}
                """));
        assertThatThrownBy(() -> source.latest(FAKE)).isInstanceOf(QuoteFetchException.class)
                .hasMessageContaining("SERVICE_KEY_IS_NOT_REGISTERED_ERROR").hasMessageNotContaining("ab+cd");

        server.reset();
        server.expect(requestTo(startsWith(DataGoKrPriceSource.BASE_URL))).andRespond(withServerError());
        assertThatThrownBy(() -> source.latest(FAKE)).isInstanceOf(QuoteFetchException.class)
                .hasMessageNotContaining("ab").hasNoCause();
    }

    @Test
    void 미국_종목은_지원하지_않는다() {
        DataGoKrPriceSource source = source(KEY);
        assertThat(source.supports(Market.US)).isFalse();
        assertThatThrownBy(() -> source.latest(new InstrumentKey(Market.US, "FAKE")))
                .isInstanceOf(QuoteFetchException.class);
    }

    private static String empty() {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                "body":{"numOfRows":1,"pageNo":1,"totalCount":0,"items":{"item":[]}}}}
                """;
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
