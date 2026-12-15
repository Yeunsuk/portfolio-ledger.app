package com.yeunsuk.ledger.adapter.price;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import com.yeunsuk.ledger.core.port.PriceSource;
import com.yeunsuk.ledger.core.port.QuoteFetchException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AutoFillPricesTest {

    private static final InstrumentKey KR_A = new InstrumentKey(Market.KR, "000010");
    private static final InstrumentKey KR_B = new InstrumentKey(Market.KR, "000020");
    private static final InstrumentKey KR_C = new InstrumentKey(Market.KR, "000030");
    private static final InstrumentKey US = new InstrumentKey(Market.US, "FAKE");
    private static final LocalDate FRIDAY = LocalDate.of(2025, 1, 3);

    private final MemoryRepository repository = new MemoryRepository();
    private final List<InstrumentKey> calls = new ArrayList<>();
    private Instant now = Instant.parse("2025-01-06T01:00:00Z");
    private boolean failing;

    private final PriceSource krx = new PriceSource() {
        @Override
        public boolean supports(Market market) {
            return market == Market.KR;
        }

        @Override
        public Optional<PriceQuote> latest(InstrumentKey instrument) {
            calls.add(instrument);
            if (failing) {
                throw new QuoteFetchException("연결 실패");
            }
            return instrument.equals(KR_A) ? Optional.of(quote(KR_A, FRIDAY, "12300", QuoteSource.DATA_GO_KR)) : Optional.empty();
        }
    };

    private AutoFillPrices autoFill(List<PriceSource> sources) {
        Clock clock = new Clock() {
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
        };
        return new AutoFillPrices(repository, sources, clock);
    }

    @Test
    void 지원하는_종목만_받아_저장하고_몇_시간_동안_다시_묻지_않는다() {
        AutoFillPrices autoFill = autoFill(List.of(krx));
        assertThat(autoFill.supports(US)).isFalse();

        autoFill.refresh(() -> List.of(KR_A, KR_B));
        autoFill.refresh(() -> List.of(KR_A, KR_B));

        assertThat(calls).containsExactly(KR_A, KR_B);
        assertThat(repository.quotes.get(KR_A).price()).isEqualByComparingTo("12300");
        assertThat(repository.quotes).doesNotContainKey(KR_B);

        autoFill.refresh(() -> List.of(KR_A, KR_B, KR_C));
        assertThat(calls).containsExactly(KR_A, KR_B, KR_C); // 새로 가져온 종목은 바로 묻는다

        now = now.plusSeconds(4 * 3600);
        autoFill.refresh(() -> List.of(KR_A, US));
        assertThat(calls).containsExactly(KR_A, KR_B, KR_C, KR_A);
    }

    @Test
    void 같은_날짜나_더_최근에_직접_입력한_값은_덮어쓰지_않는다() {
        repository.saveAll(List.of(quote(KR_A, FRIDAY, "99999", QuoteSource.MANUAL)));

        autoFill(List.of(krx)).refresh(() -> List.of(KR_A));

        assertThat(repository.quotes.get(KR_A).source()).isEqualTo(QuoteSource.MANUAL);
        assertThat(repository.saves).isEqualTo(1);
    }

    @Test
    void 실패하면_저장된_값을_두고_잠시_뒤에_다시_묻는다() {
        failing = true;
        AutoFillPrices autoFill = autoFill(List.of(krx));

        autoFill.refresh(() -> List.of(KR_A, KR_B));
        autoFill.refresh(() -> List.of(KR_A, KR_B));
        assertThat(calls).containsExactly(KR_A);

        now = now.plusSeconds(120);
        failing = false;
        autoFill.refresh(() -> List.of(KR_A, KR_B));
        assertThat(calls).containsExactly(KR_A, KR_A, KR_B);
        assertThat(repository.quotes).containsKey(KR_A);
    }

    @Test
    void 인증키가_없으면_거래_목록도_읽지_않는다() {
        autoFill(List.of()).refresh(() -> {
            throw new AssertionError("읽으면 안 된다");
        });
    }

    private static PriceQuote quote(InstrumentKey instrument, LocalDate date, String price, QuoteSource source) {
        return new PriceQuote(instrument, date, new BigDecimal(price), source, Instant.EPOCH);
    }

    private static final class MemoryRepository implements PriceQuoteRepository {

        private final Map<InstrumentKey, PriceQuote> quotes = new HashMap<>();
        private int saves;

        @Override
        public List<PriceQuote> findLatest() {
            return List.copyOf(quotes.values());
        }

        @Override
        public void saveAll(Collection<PriceQuote> newQuotes) {
            saves++;
            newQuotes.forEach(quote -> quotes.put(quote.instrument(), quote));
        }

        @Override
        public void delete(InstrumentKey instrument, LocalDate date) {
            quotes.remove(instrument);
        }
    }
}
