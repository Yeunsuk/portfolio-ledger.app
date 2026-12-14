package com.yeunsuk.ledger.core.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** 어느 날짜의 환율 조회. */
@FunctionalInterface
public interface FxRateLookup {

    /** 정확히 그 날짜의 환율. 가까운 날짜의 값으로 대신하지 않는다. */
    Optional<BigDecimal> rateOn(String currency, LocalDate date);
}
