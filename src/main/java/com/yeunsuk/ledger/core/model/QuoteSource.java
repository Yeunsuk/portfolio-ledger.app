package com.yeunsuk.ledger.core.model;

/** 시세와 환율을 얻은 방법. */
public enum QuoteSource {
    /** 화면에서 직접 입력 */
    MANUAL,
    /** 한국은행 ECOS에서 자동 조회 */
    ECOS,
    /** 공공데이터포털 금융위원회 주식시세 (전 영업일 종가) */
    DATA_GO_KR
}
