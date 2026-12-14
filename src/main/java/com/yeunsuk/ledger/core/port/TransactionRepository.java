package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.Transaction;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface TransactionRepository {

    /** 거래일 순, 같은 날은 등록 순. */
    List<Transaction> findAll();

    Optional<Transaction> findById(long id);

    Set<String> findSourceKeys(long accountId);

    /**
     * sourceKey가 같은 거래가 없을 때만 저장한다. 인자의 id는 쓰지 않는다.
     *
     * @param importBatchId 파일에서 가져온 거래가 아니면 null
     * @return 새 id. 이미 있는 거래면 빈 값
     */
    Optional<Long> insertIfAbsent(Transaction transaction, Long importBatchId);

    /**
     * 거래 내용을 고친다. 계좌, 출처, sourceKey는 바꾸지 않는다.
     * sourceKey를 다시 만들면 같은 파일을 또 올렸을 때 고친 거래가 중복으로 들어간다.
     */
    void update(Transaction transaction);

    void delete(long id);

    /** @return 삭제한 거래 수 */
    int deleteByImportBatch(long importBatchId);
}
