package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.core.model.Money;

/**
 * 파일의 예수금과 원장으로 계산한 예수금 비교. 계산은 이 파일의 신규 행을 저장했다고 보고 한다.
 *
 * @param stated     파일에 적힌 잔액
 * @param calculated 같은 날까지의 원장으로 계산한 잔액
 */
public record BalanceCheck(StatedBalance stated, Money calculated) {

    public Money difference() {
        return calculated.minus(new Money(stated.amount(), stated.currency()));
    }

    public boolean matches() {
        return difference().isZero();
    }
}
