package com.yeunsuk.ledger.adapter.price;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.PriceSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * 공공데이터포털 "금융위원회_주식시세정보"(KRX 상장 주식). 전 영업일 종가라 실시간이 아니다.
 * 인증키(ledger.data-go-kr.api-key)가 있을 때만 만든다. 국내 ETF는 다른 서비스라 찾지 못한다.
 */
@Component
@ConditionalOnExpression("!'${ledger.data-go-kr.api-key:}'.isBlank()")
class DataGoKrPriceSource implements PriceSource {

    static final String BASE_URL = "https://apis.data.go.kr/1160100/GetStockSecuritiesInfoService_V2";
    private static final String OK = "00";
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final RestClient client;
    private final String apiKey;

    @Autowired
    DataGoKrPriceSource(@Value("${ledger.data-go-kr.api-key}") String apiKey) {
        this(RestClient.builder().uriBuilderFactory(strictEncoding()).requestFactory(timeouts()).build(), apiKey);
    }

    DataGoKrPriceSource(RestClient client, String apiKey) {
        this.client = client;
        // 포털이 보여주는 키가 인코딩된 형태(%2B 등)여도 받는다. 보낼 때 다시 인코딩한다
        String key = apiKey.strip();
        this.apiKey = key.contains("%") ? URLDecoder.decode(key, StandardCharsets.UTF_8) : key;
    }

    /** 키의 +, /, = 같은 문자도 그대로 전달되도록 값 전체를 인코딩한다. */
    static DefaultUriBuilderFactory strictEncoding() {
        DefaultUriBuilderFactory factory = new DefaultUriBuilderFactory(BASE_URL);
        factory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.VALUES_ONLY);
        return factory;
    }

    @Override
    public boolean supports(Market market) {
        return market == Market.KR;
    }

    @Override
    public Optional<PriceQuote> latest(InstrumentKey instrument) {
        if (!supports(instrument.market())) {
            throw new QuoteFetchException("공공데이터포털 주식시세에서 지원하지 않는 시장: " + instrument.market());
        }
        Response response;
        try {
            response = client.get()
                    .uri("/getStockPriceInfo_V2?serviceKey={key}&resultType=json&numOfRows=1&pageNo=1&srtnCd={code}",
                            apiKey, instrument.symbol())
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientException e) {
            // 원래 예외의 메시지에는 인증키가 든 주소가 있어 넘기지 않는다
            throw new QuoteFetchException("공공데이터포털에 연결하지 못했습니다 (" + e.getClass().getSimpleName() + ")");
        }
        if (response == null) {
            throw new QuoteFetchException("공공데이터포털 응답이 비어 있습니다");
        }
        if (response.error() != null && response.error().header() != null) {
            throw new QuoteFetchException("공공데이터포털 조회 실패: " + response.error().header().errMsg());
        }
        if (response.response() == null || response.response().header() == null) {
            throw new QuoteFetchException("공공데이터포털 응답 형식이 다릅니다");
        }
        if (!OK.equals(response.response().header().resultCode())) {
            throw new QuoteFetchException("공공데이터포털 조회 실패: " + response.response().header().resultCode()
                    + " " + response.response().header().resultMsg());
        }
        Body body = response.response().body();
        if (body == null || body.items() == null || body.items().item() == null || body.items().item().isEmpty()) {
            return Optional.empty();
        }
        Item item = body.items().item().getFirst();
        if (!instrument.symbol().equals(item.srtnCd())) {
            return Optional.empty();
        }
        try {
            return Optional.of(new PriceQuote(instrument, LocalDate.parse(item.basDt(), DAY),
                    new BigDecimal(item.clpr().replace(",", "")), QuoteSource.DATA_GO_KR, Instant.now()));
        } catch (RuntimeException e) {
            throw new QuoteFetchException("공공데이터포털 가격을 읽지 못했습니다");
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(@JsonProperty("response") Envelope response,
            @JsonProperty("OpenAPI_ServiceResponse") ErrorEnvelope error) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Envelope(@JsonProperty("header") Header header, @JsonProperty("body") Body body) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Header(@JsonProperty("resultCode") String resultCode, @JsonProperty("resultMsg") String resultMsg) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Body(@JsonProperty("items") Items items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Items(@JsonProperty("item") @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) List<Item> item) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(@JsonProperty("basDt") String basDt, @JsonProperty("srtnCd") String srtnCd,
            @JsonProperty("clpr") String clpr) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorEnvelope(@JsonProperty("cmmMsgHeader") ErrorHeader header) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorHeader(@JsonProperty("errMsg") String errMsg) {
    }
}
