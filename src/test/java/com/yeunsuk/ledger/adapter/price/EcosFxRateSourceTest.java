package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class EcosFxRateSourceTest {

    private static final String KEY = "TESTKEY123";
    private static final String URL = EcosFxRateSource.BASE_URL + "/StatisticSearch/" + KEY
            + "/json/kr/1/1000/731Y001/D/20250103/20250106/0000001";

    private MockRestServiceServer server;
    private EcosFxRateSource source;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(EcosFxRateSource.BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        source = new EcosFxRateSource(builder.build(), KEY);
    }

    @Test
    void 영업일_환율을_읽는다() {
        respond("""
                {"StatisticSearch":{"list_total_count":2,"row":[
                {"STAT_CODE":"731Y001","ITEM_NAME1":"원/미국달러(매매기준율)","TIME":"20250103","DATA_VALUE":"1470.5"},
                {"STAT_CODE":"731Y001","ITEM_NAME1":"원/미국달러(매매기준율)","TIME":"20250106","DATA_VALUE":"1,468"}]}}
                """);

        List<FxRate> rates = fetch();

        assertThat(rates).extracting(FxRate::date)
                .containsExactly(LocalDate.of(2025, 1, 3), LocalDate.of(2025, 1, 6));
        assertThat(rates.get(0).rate()).isEqualByComparingTo("1470.5");
        assertThat(rates.get(1).rate()).isEqualByComparingTo("1468");
        assertThat(rates).allSatisfy(rate -> assertThat(rate.source()).isEqualTo(QuoteSource.ECOS));
    }

    @Test
    void 자료가_없는_기간은_빈_목록이다() {
        respond("""
                {"RESULT":{"CODE":"INFO-200","MESSAGE":"해당하는 데이터가 없습니다."}}
                """);

        assertThat(fetch()).isEmpty();
    }

    @Test
    void 인증키가_틀리면_키를_드러내지_않고_실패한다() {
        respond("""
                {"RESULT":{"CODE":"INFO-100","MESSAGE":"인증키가 유효하지 않습니다."}}
                """);

        assertThatThrownBy(this::fetch).isInstanceOf(QuoteFetchException.class)
                .hasMessageContaining("INFO-100").hasMessageNotContaining(KEY);
    }

    @Test
    void 서버_오류도_키를_드러내지_않는다() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(this::fetch).isInstanceOf(QuoteFetchException.class)
                .hasMessageNotContaining(KEY).hasNoCause();
    }

    @Test
    void 지원하지_않는_통화는_묻지_않는다() {
        assertThatThrownBy(() -> source.fetch("JPY", LocalDate.of(2025, 1, 3), LocalDate.of(2025, 1, 6)))
                .isInstanceOf(QuoteFetchException.class);
        server.verify();
    }

    private void respond(String json) {
        server.expect(requestTo(URL)).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    private List<FxRate> fetch() {
        List<FxRate> rates = source.fetch("USD", LocalDate.of(2025, 1, 3), LocalDate.of(2025, 1, 6));
        server.verify();
        return rates;
    }
}
