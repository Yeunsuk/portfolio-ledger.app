package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.FxRateSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class AutoFillFxRatesTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 2025-01-08 수요일 */
    private static final LocalDate TODAY = LocalDate.of(2025, 1, 8);

    private final MemoryRepository repository = new MemoryRepository();
    private final List<String> calls = new ArrayList<>();
    private final MutableClock clock = new MutableClock(TODAY.atTime(10, 0).atZone(SEOUL).toInstant());
    private FxRateSource ecos = (currency, from, to) -> {
        calls.add(from + ".." + to);
        // 2025-01-03(금), 01-06(월), 01-07(화)에만 값이 있다
        return List.of(ecos("2025-01-03", "1470"), ecos("2025-01-06", "1460"), ecos("2025-01-07", "1455")).stream()
                .filter(rate -> !rate.date().isBefore(from) && !rate.date().isAfter(to)).toList();
    };

    @Test
    void 주말이면_직전_영업일_값을_그_날짜로_저장한다() {
        Optional<BigDecimal> rate = autoFill().rateOn("USD", LocalDate.of(2025, 1, 5));

        assertThat(rate).contains(new BigDecimal("1470"));
        assertThat(repository.find(LocalDate.of(2025, 1, 5)).source()).isEqualTo(QuoteSource.ECOS);
        assertThat(calls).containsExactly("2024-12-26..2025-01-05");

        autoFill().rateOn("USD", LocalDate.of(2025, 1, 5));
        assertThat(calls).hasSize(1); // 저장한 값을 다시 쓴다
    }

    @Test
    void 직접_입력한_값이_있으면_묻지_않는다() {
        repository.save(new FxRate("USD", LocalDate.of(2025, 1, 6), new BigDecimal("1500"), QuoteSource.MANUAL, Instant.EPOCH));

        assertThat(autoFill().rateOn("USD", LocalDate.of(2025, 1, 6))).contains(new BigDecimal("1500"));
        assertThat(calls).isEmpty();
    }

    @Test
    void 미래_날짜와_인증키가_없을_때는_묻지_않는다() {
        assertThat(autoFill().rateOn("USD", TODAY.plusDays(1))).isEmpty();
        assertThat(new AutoFillFxRates(repository, Optional.empty(), clock).rateOn("USD", TODAY)).isEmpty();
        assertThat(calls).isEmpty();
    }

    @Test
    void 조회에_실패하면_빈_값을_주고_잠시_다시_묻지_않는다() {
        ecos = (currency, from, to) -> {
            calls.add("실패");
            throw new QuoteFetchException("연결 실패");
        };
        AutoFillFxRates autoFill = autoFill();

        assertThat(autoFill.rateOn("USD", LocalDate.of(2025, 1, 6))).isEmpty();
        assertThat(autoFill.rateOn("USD", LocalDate.of(2025, 1, 7))).isEmpty();
        assertThat(calls).hasSize(1);

        clock.advance(Duration.ofMinutes(2));
        autoFill.rateOn("USD", LocalDate.of(2025, 1, 7));
        assertThat(calls).hasSize(2);
    }

    @Test
    void 최신_환율은_빠진_날짜만_받고_오늘_값이_없으면_한_시간에_한_번만_묻는다() {
        repository.save(new FxRate("USD", LocalDate.of(2025, 1, 6), new BigDecimal("1500"), QuoteSource.MANUAL, Instant.EPOCH));
        AutoFillFxRates autoFill = autoFill();

        autoFill.refreshCurrent("USD");
        autoFill.refreshCurrent("USD");

        assertThat(calls).containsExactly("2025-01-07..2025-01-08");
        assertThat(repository.find(LocalDate.of(2025, 1, 7)).rate()).isEqualByComparingTo("1455");
        assertThat(repository.find(LocalDate.of(2025, 1, 6)).source()).isEqualTo(QuoteSource.MANUAL);

        clock.advance(Duration.ofMinutes(61));
        autoFill.refreshCurrent("USD");
        assertThat(calls).containsExactly("2025-01-07..2025-01-08", "2025-01-08..2025-01-08");
    }

    @Test
    void 처음에는_최근_2주를_받고_오늘_값이_있으면_묻지_않는다() {
        AutoFillFxRates autoFill = autoFill();
        autoFill.refreshCurrent("USD");
        assertThat(calls).containsExactly("2024-12-25..2025-01-08");

        repository.save(new FxRate("USD", TODAY, new BigDecimal("1450"), QuoteSource.MANUAL, Instant.EPOCH));
        clock.advance(Duration.ofHours(2));
        autoFill.refreshCurrent("USD");
        assertThat(calls).hasSize(1);
    }

    private AutoFillFxRates autoFill() {
        return new AutoFillFxRates(repository, Optional.of((currency, from, to) -> ecos.fetch(currency, from, to)), clock);
    }

    private static FxRate ecos(String date, String rate) {
        return new FxRate("USD", LocalDate.parse(date), new BigDecimal(rate), QuoteSource.ECOS, Instant.EPOCH);
    }

    private static final class MemoryRepository implements FxRateRepository {

        private final TreeMap<LocalDate, FxRate> rates = new TreeMap<>();

        FxRate find(LocalDate date) {
            return rates.get(date);
        }

        @Override
        public Optional<BigDecimal> rateOn(String currency, LocalDate date) {
            return Optional.ofNullable(rates.get(date)).map(FxRate::rate);
        }

        @Override
        public List<FxRate> findAll() {
            return rates.descendingMap().values().stream().toList();
        }

        @Override
        public List<FxRate> findLatest() {
            return rates.values().stream().max(Comparator.comparing(FxRate::date)).stream().toList();
        }

        @Override
        public void save(FxRate rate) {
            rates.put(rate.date(), rate);
        }

        @Override
        public void delete(String currency, LocalDate date) {
            rates.remove(date);
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return SEOUL;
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
