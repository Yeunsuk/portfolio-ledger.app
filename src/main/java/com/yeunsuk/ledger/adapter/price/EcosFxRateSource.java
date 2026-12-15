package com.yeunsuk.ledger.adapter.price;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.FxRateSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 한국은행 ECOS의 "주요국 통화의 대원화환율"(통계표 731Y001, 일별 매매기준율).
 * 인증키(ledger.ecos.api-key)가 있을 때만 만든다.
 */
@Component
@ConditionalOnExpression("!'${ledger.ecos.api-key:}'.isBlank()")
class EcosFxRateSource implements FxRateSource {

    static final String BASE_URL = "https://ecos.bok.or.kr/api";
    private static final String TABLE = "731Y001";
    private static final Map<String, String> ITEMS = Map.of("USD", "0000001");
    private static final String NO_DATA = "INFO-200";
    /** 한 번에 받는 행 수. 1,000일 안의 영업일은 이보다 적다. */
    private static final int MAX_ROWS = 1000;
    private static final int MAX_DAYS = 1000;
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final RestClient client;
    private final String apiKey;

    @Autowired
    EcosFxRateSource(@Value("${ledger.ecos.api-key}") String apiKey) {
        this(RestClient.builder().baseUrl(BASE_URL).requestFactory(timeouts()).build(), apiKey);
    }

    EcosFxRateSource(RestClient client, String apiKey) {
        this.client = client;
        this.apiKey = apiKey.strip();
    }

    @Override
    public List<FxRate> fetch(String currency, LocalDate from, LocalDate to) {
        String item = ITEMS.get(currency);
        if (item == null) {
            throw new QuoteFetchException("한국은행 환율에서 지원하지 않는 통화: " + currency);
        }
        List<FxRate> rates = new ArrayList<>();
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(MAX_DAYS)) {
            LocalDate end = start.plusDays(MAX_DAYS - 1).isBefore(to) ? start.plusDays(MAX_DAYS - 1) : to;
            rates.addAll(fetchWindow(currency, item, start, end));
        }
        return rates;
    }

    private List<FxRate> fetchWindow(String currency, String item, LocalDate from, LocalDate to) {
        Response response;
        try {
            response = client.get()
                    .uri("/StatisticSearch/{key}/json/kr/1/{rows}/{table}/D/{from}/{to}/{item}",
                            apiKey, MAX_ROWS, TABLE, from.format(DAY), to.format(DAY), item)
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientException e) {
            // 원래 예외의 메시지에는 인증키가 든 주소가 있어 넘기지 않는다
            throw new QuoteFetchException("한국은행 환율 서버에 연결하지 못했습니다 (" + e.getClass().getSimpleName() + ")");
        }
        if (response == null) {
            throw new QuoteFetchException("한국은행 환율 응답이 비어 있습니다");
        }
        if (response.result() != null) {
            if (NO_DATA.equals(response.result().code())) {
                return List.of();
            }
            throw new QuoteFetchException(
                    "한국은행 환율 조회 실패: " + response.result().code() + " " + response.result().message());
        }
        if (response.search() == null || response.search().row() == null) {
            throw new QuoteFetchException("한국은행 환율 응답 형식이 다릅니다");
        }
        Instant now = Instant.now();
        try {
            return response.search().row().stream()
                    .map(row -> new FxRate(currency, LocalDate.parse(row.time(), DAY),
                            new BigDecimal(row.value().replace(",", "")), QuoteSource.ECOS, now))
                    .toList();
        } catch (RuntimeException e) {
            throw new QuoteFetchException("한국은행 환율 값을 읽지 못했습니다");
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(@JsonProperty("StatisticSearch") Search search, @JsonProperty("RESULT") Result result) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Search(@JsonProperty("row") List<Row> row) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Row(@JsonProperty("TIME") String time, @JsonProperty("DATA_VALUE") String value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Result(@JsonProperty("CODE") String code, @JsonProperty("MESSAGE") String message) {
    }
}
