package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.FxRate;
import java.time.LocalDate;
import java.util.List;

public interface FxRateRepository extends FxRateLookup {

    /** 최근 날짜부터. */
    List<FxRate> findAll();

    /** 통화마다 날짜가 가장 늦은 환율 하나. */
    List<FxRate> findLatest();

    /** 같은 통화, 같은 날짜의 값은 덮어쓴다. */
    void save(FxRate rate);

    void delete(String currency, LocalDate date);
}
