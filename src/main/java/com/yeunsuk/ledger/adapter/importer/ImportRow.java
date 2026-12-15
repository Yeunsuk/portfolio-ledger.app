package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.input.MissingInfo;
import com.yeunsuk.ledger.adapter.input.MissingInfoException;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.Transaction;
import java.util.List;

/**
 * 미리보기 한 줄.
 *
 * @param number      머리글을 뺀 행 번호 (1부터)
 * @param transaction 종목 거래가 아니면 null
 * @param cashFlow    입금·환전·이용료가 아니면 null. UNKNOWN이면 둘 다 null
 * @param problem     UNKNOWN인 이유. 나머지는 null
 * @param missing     사용자가 알려주면 해석할 수 있는 정보
 * @param raw         파일에 있던 값
 */
public record ImportRow(long number, Status status, Transaction transaction, CashFlow cashFlow, String problem,
        List<MissingInfo> missing, List<String> raw) {

    public enum Status {
        NEW,
        DUPLICATE,
        /** 거래로 해석하지 못한 행. 건너뛰지 않고 사용자에게 보여준다. */
        UNKNOWN,
        /** 종류는 알지만 저장할 것이 없는 행. 이유를 보여준다. */
        SKIPPED
    }

    static ImportRow parsed(long number, Transaction transaction, List<String> raw) {
        return new ImportRow(number, Status.NEW, transaction, null, null, List.of(), List.copyOf(raw));
    }

    static ImportRow parsed(long number, CashFlow cashFlow, List<String> raw) {
        return new ImportRow(number, Status.NEW, null, cashFlow, null, List.of(), List.copyOf(raw));
    }

    static ImportRow unknown(long number, IllegalArgumentException cause, List<String> raw) {
        return new ImportRow(number, Status.UNKNOWN, null, null, cause.getMessage(),
                cause instanceof MissingInfoException e ? e.missing() : List.of(), List.copyOf(raw));
    }

    static ImportRow skipped(long number, String reason, List<String> raw) {
        return new ImportRow(number, Status.SKIPPED, null, null, reason, List.of(), List.copyOf(raw));
    }

    /** NEW·DUPLICATE 행의 중복 방지 키. */
    String sourceKey() {
        return transaction != null ? transaction.sourceKey() : cashFlow.sourceKey();
    }

    ImportRow asDuplicate() {
        return new ImportRow(number, Status.DUPLICATE, transaction, cashFlow, problem, missing, raw);
    }
}
