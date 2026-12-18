package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.CashFlow;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

public interface CashFlowRepository {

    /** 날짜순. */
    List<CashFlow> findAll();

    Set<String> findSourceKeys(long accountId);

    void insert(CashFlow flow, long importBatchId);

    /**
     * 달러 금액이 비어 있는 이용료에 달러 금액을 채운다.
     *
     * @return 바꾼 건수 (0 또는 1)
     */
    int fillInterestUsd(long accountId, String sourceKey, BigDecimal usd);

    /** @return 삭제한 건수 */
    int deleteByImportBatch(long importBatchId);
}
