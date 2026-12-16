package com.yeunsuk.ledger.adapter.price;

import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.port.FxRateLookup;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.FxRateSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import com.yeunsuk.ledger.adapter.persistence.DataView;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * 환율 표에 없는 날짜는 외부(한국은행)에서 받아 저장한다. 외부 조회가 꺼져 있거나 실패하면 표의 값만 쓴다.
 * 직접 입력한 값은 덮어쓰지 않는다.
 */
@Primary
@Component
public class AutoFillFxRates implements FxRateLookup {

    private static final Logger log = LoggerFactory.getLogger(AutoFillFxRates.class);

    /** 주말과 연휴에는 이 기간 안의 가장 최근 영업일 환율을 쓴다. */
    private static final int HOLIDAY_DAYS = 10;
    /** 처음 조회할 때 받아 두는 기간. */
    private static final int FIRST_FETCH_DAYS = 14;
    /** 오늘 환율이 아직 없을 때 다시 조회하는 간격. */
    private static final Duration CURRENT_INTERVAL = Duration.ofHours(1);
    /** 조회에 실패하면 잠시 쉰다. 화면마다 연결 대기 시간이 쌓이지 않게 한다. */
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofMinutes(1);

    private final FxRateRepository repository;
    private final Optional<FxRateSource> source;
    private final Clock clock;
    private Instant pausedUntil = Instant.MIN;
    private Instant nextCurrentCheck = Instant.MIN;

    @Autowired
    AutoFillFxRates(FxRateRepository repository, Optional<FxRateSource> source) {
        this(repository, source, Clock.systemDefaultZone());
    }

    AutoFillFxRates(FxRateRepository repository, Optional<FxRateSource> source, Clock clock) {
        this.repository = repository;
        this.source = source;
        this.clock = clock;
    }

    /** 외부 조회를 쓰는지. */
    public boolean enabled() {
        return source.isPresent();
    }

    /** 표에 없으면 그날(휴일이면 직전 영업일)의 환율을 받아 그 날짜로 저장한다. */
    @Override
    public synchronized Optional<BigDecimal> rateOn(String currency, LocalDate date) {
        Optional<BigDecimal> stored = repository.rateOn(currency, date);
        // 샘플 데이터를 보는 중에는 외부에서 받지 않는다. 받은 값이 샘플 DB에 들어가고 조회 주기만 쓰게 된다
        if (stored.isPresent() || date.isAfter(LocalDate.now(clock)) || DataView.isDemo()) {
            return stored;
        }
        return fetch(currency, date.minusDays(HOLIDAY_DAYS), date).stream()
                .max(Comparator.comparing(FxRate::date))
                .map(found -> {
                    repository.save(new FxRate(currency, date, found.rate(), found.source(), clock.instant()));
                    return found.rate();
                });
    }

    /** 가장 최근 환율이 오늘 것이 아니면 최근 환율을 받아 둔다. 오늘 값이 없으면 한 시간에 한 번만 다시 묻는다. */
    public synchronized void refreshCurrent(String currency) {
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant();
        Optional<LocalDate> latest = repository.findLatest().stream()
                .filter(rate -> rate.currency().equals(currency)).map(FxRate::date).findFirst();
        if (source.isEmpty() || DataView.isDemo() || latest.filter(date -> !date.isBefore(today)).isPresent() || now.isBefore(nextCurrentCheck)) {
            return;
        }
        nextCurrentCheck = now.plus(CURRENT_INTERVAL);
        LocalDate from = latest.map(date -> date.plusDays(1))
                .filter(date -> date.isAfter(today.minusDays(FIRST_FETCH_DAYS)))
                .orElse(today.minusDays(FIRST_FETCH_DAYS));
        for (FxRate rate : fetch(currency, from, today)) {
            if (repository.rateOn(currency, rate.date()).isEmpty()) {
                repository.save(rate);
            }
        }
    }

    private List<FxRate> fetch(String currency, LocalDate from, LocalDate to) {
        if (source.isEmpty() || clock.instant().isBefore(pausedUntil)) {
            return List.of();
        }
        try {
            return source.get().fetch(currency, from, to);
        } catch (QuoteFetchException e) {
            log.warn("환율 자동 조회 실패, 저장된 값을 씁니다: {}", e.getMessage());
            pausedUntil = clock.instant().plus(PAUSE_AFTER_FAILURE);
            return List.of();
        }
    }
}
