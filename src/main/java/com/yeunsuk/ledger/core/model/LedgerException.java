package com.yeunsuk.ledger.core.model;

/** 원장이 모순되어 계산할 수 없을 때. 매수 내역 없이 매도만 있는 경우 등. */
public class LedgerException extends IllegalArgumentException {

    private final Transaction transaction;

    public LedgerException(Transaction transaction, Throwable cause) {
        super(cause.getMessage(), cause);
        this.transaction = transaction;
    }

    /** 계산을 멈추게 한 거래. */
    public Transaction transaction() {
        return transaction;
    }
}
