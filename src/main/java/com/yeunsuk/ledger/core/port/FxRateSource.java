package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.FxRate;
import java.time.LocalDate;
import java.util.List;

/** 외부에서 환율을 받아 온다. */
@FunctionalInterface
public interface FxRateSource {

    /**
     * 기간 안의 영업일 환율을 날짜순으로 준다. 값이 없으면 빈 목록이다.
     *
     * @throws QuoteFetchException 조회에 실패했을 때
     */
    List<FxRate> fetch(String currency, LocalDate from, LocalDate to);
}
