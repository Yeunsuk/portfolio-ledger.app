package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.ImportBatch;
import java.util.List;

public interface ImportBatchRepository {

    /** 저장하고 새 id를 돌려준다. 인자의 id는 쓰지 않는다. */
    long insert(ImportBatch batch);

    /** 최근에 가져온 순서. */
    List<ImportBatch> findAll();

    void delete(long id);
}
