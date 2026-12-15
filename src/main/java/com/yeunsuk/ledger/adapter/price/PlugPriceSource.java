package com.yeunsuk.ledger.adapter.price;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.PriceSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * NH투자증권 namuh PLUG 해외주식 일봉에서 미국 종목의 최근 종가를 받는다 (설계서 8.1.1).
 * 앱키와 앱시크릿(ledger.namuh-plug.*)이 둘 다 있을 때만 만든다.
 *
 * <p>토큰은 24시간 유효하고 다시 발급하면 보안 알림이 가므로 메모리에 두고 만료되거나 401이 올 때만 다시 받는다.
 */
@Component
@ConditionalOnExpression("!'${ledger.namuh-plug.api-key:}'.isBlank() and !'${ledger.namuh-plug.app-secret:}'.isBlank()")
class PlugPriceSource implements PriceSource {

    static final String BASE_URL = "https://api.nhplug.com:8443";
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    /** 정규장이 끝나고 일봉이 확정됐다고 보는 시각. 그 전의 오늘 일봉은 장중 값이라 쓰지 않는다 */
    private static final LocalTime CLOSE_SETTLED = LocalTime.of(16, 30);
    private static final Duration EXPIRY_MARGIN = Duration.ofMinutes(1);
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final RestClient client;
    private final String appKey;
    private final String appSecret;
    private final Clock clock;
    private String token;
    private Instant tokenExpiresAt = Instant.MIN;

    @Autowired
    PlugPriceSource(@Value("${ledger.namuh-plug.api-key}") String appKey,
            @Value("${ledger.namuh-plug.app-secret}") String appSecret) {
        this(RestClient.builder().uriBuilderFactory(strictEncoding()).requestFactory(timeouts()).build(),
                appKey, appSecret, Clock.systemUTC());
    }

    PlugPriceSource(RestClient client, String appKey, String appSecret, Clock clock) {
        this.client = client;
        this.appKey = appKey.strip();
        this.appSecret = appSecret.strip();
        this.clock = clock;
    }

    /** 앱키와 시크릿의 +, /, = 같은 문자도 그대로 전달되도록 값 전체를 인코딩한다. */
    static DefaultUriBuilderFactory strictEncoding() {
        DefaultUriBuilderFactory factory = new DefaultUriBuilderFactory(BASE_URL);
        factory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.VALUES_ONLY);
        return factory;
    }

    @Override
    public boolean supports(Market market) {
        return market == Market.US;
    }

    @Override
    public synchronized Optional<PriceQuote> latest(InstrumentKey instrument) {
        if (!supports(instrument.market())) {
            throw new QuoteFetchException("namuh PLUG 해외 시세에서 지원하지 않는 시장: " + instrument.market());
        }
        ZonedDateTime now = clock.instant().atZone(NEW_YORK);
        PeriodResponse response;
        try {
            response = period(instrument.symbol(), now.toLocalDate());
        } catch (HttpClientErrorException.Unauthorized e) {
            // 토큰이 만료됐거나 무효다. 한 번만 다시 받는다
            token = null;
            try {
                response = period(instrument.symbol(), now.toLocalDate());
            } catch (HttpClientErrorException.Unauthorized again) {
                throw new QuoteFetchException("namuh PLUG 인증이 거부됐습니다 (HTTP 401)");
            }
        }
        // 오늘 일봉은 미국 장이 끝난 뒤에만 종가로 본다
        LocalDate lastClosed = now.toLocalTime().isBefore(CLOSE_SETTLED) ? now.toLocalDate().minusDays(1) : now.toLocalDate();
        List<Bar> bars = response == null || response.bars() == null ? List.of() : response.bars();
        try {
            return bars.stream()
                    .filter(bar -> bar.tradeDate() != null && bar.close() != null && bar.close().signum() > 0)
                    .map(bar -> new PriceQuote(instrument, LocalDate.parse(String.valueOf(bar.tradeDate()), DAY),
                            bar.close(), QuoteSource.NAMUH_PLUG, clock.instant()))
                    .filter(quote -> !quote.date().isAfter(lastClosed))
                    .findFirst();
        } catch (RuntimeException e) {
            throw new QuoteFetchException("namuh PLUG 가격을 읽지 못했습니다");
        }
    }

    private PeriodResponse period(String symbol, LocalDate endDate) {
        String bearer = token();
        try {
            return client.post()
                    .uri("/gbstock/quote/v1/period")
                    .header("Authorization", "Bearer " + bearer)
                    .contentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8))
                    .body(Map.of("Input_0", Map.of(
                            "iem_cd", symbol,
                            "end_dt", endDate.format(DAY),
                            "count", "5",
                            "maxavg", "0",
                            "gubun", "3", // 일봉
                            "xtick", "0001",
                            "today_cls", "0",
                            "market_cls", "1"))) // 정규장
                    .retrieve()
                    .body(PeriodResponse.class);
        } catch (HttpClientErrorException.Unauthorized e) {
            throw e;
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new QuoteFetchException("namuh PLUG 조회 한도(초당 5건)를 넘었습니다");
        } catch (RestClientException e) {
            throw new QuoteFetchException("namuh PLUG 시세를 받지 못했습니다 (" + describe(e) + ")");
        }
    }

    private String token() {
        if (token != null && clock.instant().isBefore(tokenExpiresAt)) {
            return token;
        }
        TokenResponse response;
        try {
            response = client.post()
                    .uri("/oauth2/token?appkey={key}&appsecretkey={secret}&grant_type=client_credentials&scope=oob",
                            appKey, appSecret)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .retrieve()
                    .body(TokenResponse.class);
        } catch (RestClientException e) {
            // 원래 예외의 메시지에는 앱키와 시크릿이 든 주소가 있어 넘기지 않는다
            throw new QuoteFetchException("namuh PLUG 토큰을 받지 못했습니다 (" + describe(e) + ")");
        }
        if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
            throw new QuoteFetchException("namuh PLUG 토큰 응답이 비어 있습니다");
        }
        long seconds = response.expiresIn() == null ? 86_400 : response.expiresIn();
        token = response.accessToken();
        tokenExpiresAt = clock.instant().plusSeconds(seconds).minus(EXPIRY_MARGIN);
        return token;
    }

    /** 상태 코드나 예외 종류만 남긴다. 본문과 주소에는 비밀값이 있을 수 있다. */
    private static String describe(RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            HttpStatus status = HttpStatus.resolve(response.getStatusCode().value());
            return "HTTP " + response.getStatusCode().value() + (status == null ? "" : " " + status.getReasonPhrase());
        }
        return e.getClass().getSimpleName();
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenResponse(@JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") Long expiresIn) {
    }

    /** Output_1은 최신순 일봉이다. 가격은 숫자로 오고 날짜는 숫자나 문자열일 수 있다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PeriodResponse(@JsonProperty("Output_1") List<Bar> bars, @JsonProperty("rsp_msg") String message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Bar(@JsonProperty("trade_date") Object tradeDate, @JsonProperty("close_prc") BigDecimal close) {
    }
}
