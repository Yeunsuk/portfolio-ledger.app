package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import java.util.Optional;

/** 외부에서 종목의 최근 가격을 받아 온다. */
public interface PriceSource {

    /** 이 시장의 종목을 조회할 수 있는지. */
    boolean supports(Market market);

    /**
     * 가장 최근 영업일의 종가. 모르는 종목이면 빈 값이다.
     *
     * @throws QuoteFetchException 조회에 실패했을 때
     */
    Optional<PriceQuote> latest(InstrumentKey instrument);
}
