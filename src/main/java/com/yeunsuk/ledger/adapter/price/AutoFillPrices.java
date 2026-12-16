package com.yeunsuk.ledger.adapter.price;

import com.yeunsuk.ledger.adapter.persistence.DataView;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import com.yeunsuk.ledger.core.port.PriceSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 외부 시세를 받아 저장한다. 전 영업일 종가라 종목마다 몇 시간에 한 번만 묻는다.
 * 저장된 값이 같은 날짜이거나 더 최근이면(직접 입력 포함) 덮어쓰지 않는다.
 */
@Component
public class AutoFillPrices {

    private static final Logger log = LoggerFactory.getLogger(AutoFillPrices.class);

    private static final Duration INTERVAL = Duration.ofHours(3);
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofMinutes(1);

    private final PriceQuoteRepository repository;
    private final List<PriceSource> sources;
    private final Clock clock;
    /** 종목마다 다음에 물을 시각. 새로 가져온 종목은 바로 묻는다. */
    private final Map<InstrumentKey, Instant> nextCheck = new HashMap<>();
    private Instant pausedUntil = Instant.MIN;

    @Autowired
    AutoFillPrices(PriceQuoteRepository repository, List<PriceSource> sources) {
        this(repository, sources, Clock.systemDefaultZone());
    }

    AutoFillPrices(PriceQuoteRepository repository, List<PriceSource> sources, Clock clock) {
        this.repository = repository;
        this.sources = List.copyOf(sources);
        this.clock = clock;
    }

    /** 자동 조회할 수 있는 종목인지. */
    public boolean supports(InstrumentKey instrument) {
        return sources.stream().anyMatch(source -> source.supports(instrument.market()));
    }

    /** @param instruments 인증키가 없거나 쉬는 중이면 부르지 않는다 */
    public synchronized void refresh(Supplier<? extends Collection<InstrumentKey>> instruments) {
        Instant now = clock.instant();
        // 샘플 데이터를 보는 중에는 묻지 않는다. 같은 종목을 실제 자산에서 3시간 동안 못 묻게 된다
        if (sources.isEmpty() || now.isBefore(pausedUntil) || DataView.isDemo()) {
            return;
        }
        List<InstrumentKey> due = instruments.get().stream()
                .filter(this::supports)
                .filter(instrument -> !now.isBefore(nextCheck.getOrDefault(instrument, Instant.MIN)))
                .toList();
        if (due.isEmpty()) {
            return;
        }
        Map<InstrumentKey, LocalDate> stored = repository.findLatest().stream()
                .collect(Collectors.toMap(PriceQuote::instrument, PriceQuote::date, (a, b) -> a.isAfter(b) ? a : b));
        List<PriceQuote> fresh = new ArrayList<>();
        try {
            for (InstrumentKey instrument : due) {
                sources.stream().filter(source -> source.supports(instrument.market())).findFirst()
                        .flatMap(source -> source.latest(instrument))
                        .filter(quote -> stored.getOrDefault(instrument, LocalDate.MIN).isBefore(quote.date()))
                        .ifPresent(fresh::add);
                nextCheck.put(instrument, now.plus(INTERVAL));
            }
        } catch (QuoteFetchException e) {
            log.warn("현재가 자동 조회 실패, 저장된 값을 씁니다: {}", e.getMessage());
            pausedUntil = now.plus(PAUSE_AFTER_FAILURE);
        }
        if (!fresh.isEmpty()) {
            repository.saveAll(fresh);
        }
    }
}
