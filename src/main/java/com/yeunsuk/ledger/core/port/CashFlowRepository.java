package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.CashFlow;
import java.util.List;
import java.util.Set;

public interface CashFlowRepository {

    /** 날짜순. */
    List<CashFlow> findAll();

    Set<String> findSourceKeys(long accountId);

    void insert(CashFlow flow, long importBatchId);

    /** @return 삭제한 건수 */
    int deleteByImportBatch(long importBatchId);
}
