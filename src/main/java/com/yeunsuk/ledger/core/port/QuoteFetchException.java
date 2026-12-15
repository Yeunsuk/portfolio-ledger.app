package com.yeunsuk.ledger.core.port;

/** 외부 시세·환율 조회 실패. 메시지에 인증키나 주소를 넣지 않는다. */
public class QuoteFetchException extends RuntimeException {

    public QuoteFetchException(String message) {
        super(message);
    }
}
