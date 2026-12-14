package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.core.model.Transaction;
import java.util.List;

/**
 * 미리보기 한 줄.
 *
 * @param number      머리글을 뺀 행 번호 (1부터)
 * @param transaction UNKNOWN이면 null
 * @param problem     UNKNOWN인 이유. 아니면 null
 * @param raw         파일에 있던 값
 */
public record ImportRow(long number, Status status, Transaction transaction, String problem, List<String> raw) {

    public enum Status {
        NEW,
        DUPLICATE,
        /** 거래로 해석하지 못한 행. 건너뛰지 않고 사용자에게 보여준다. */
        UNKNOWN
    }

    static ImportRow parsed(long number, Transaction transaction, List<String> raw) {
        return new ImportRow(number, Status.NEW, transaction, null, List.copyOf(raw));
    }

    static ImportRow unknown(long number, String problem, List<String> raw) {
        return new ImportRow(number, Status.UNKNOWN, null, problem, List.copyOf(raw));
    }

    ImportRow asDuplicate() {
        return new ImportRow(number, Status.DUPLICATE, transaction, problem, raw);
    }
}
