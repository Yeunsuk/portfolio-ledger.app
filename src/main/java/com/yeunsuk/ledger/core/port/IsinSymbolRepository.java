package com.yeunsuk.ledger.core.port;

import java.util.Optional;

/** ISIN(국제 증권 식별 번호)과 티커의 연결. */
public interface IsinSymbolRepository {

    Optional<String> findSymbol(String isin);

    /** 이미 있으면 덮어쓴다. 저장된 거래의 종목 코드는 바뀌지 않는다. */
    void save(String isin, String symbol);
}
