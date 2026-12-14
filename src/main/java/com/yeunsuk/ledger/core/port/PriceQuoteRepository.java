package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.PriceQuote;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface PriceQuoteRepository {

    /** 종목마다 날짜가 가장 늦은 가격 하나. */
    List<PriceQuote> findLatest();

    /** 모두 저장하거나 하나도 저장하지 않는다. 같은 종목, 같은 날짜의 값은 덮어쓴다. */
    void saveAll(Collection<PriceQuote> quotes);

    void delete(InstrumentKey instrument, LocalDate date);
}
