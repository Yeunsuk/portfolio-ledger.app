package com.yeunsuk.ledger.core.model;

public enum CashFlowType {
    /** 은행에서 증권 계좌로 입금 */
    DEPOSIT,
    /** 원화를 달러로 환전 */
    EXCHANGE,
    /** 예탁금이용료. 이름과 달리 증권사가 예수금에 붙여 주는 이자다 */
    INTEREST
}
