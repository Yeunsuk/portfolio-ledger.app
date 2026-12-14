package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 한 통화로 표시한 손익 요약. 종목·계좌·전체 합계에 같은 형태를 쓴다.
 *
 * @param marketValue   평가액. 현재가나 환율을 모르는 보유 종목이 하나라도 있으면 빈 값
 * @param remainingCost 남은 원가
 * @param soldCost      지금까지 매도로 차감된 원가
 * @param realized      실현손익
 * @param netDividend   누적 세후 배당
 */
public record ProfitSummary(
        Optional<Money> marketValue,
        Money remainingCost,
        Money soldCost,
        Money realized,
        Money netDividend) {

    public static ProfitSummary zero(String currency) {
        Money zero = Money.zero(currency);
        return new ProfitSummary(Optional.of(zero), zero, zero, zero, zero);
    }

    public ProfitSummary plus(ProfitSummary other) {
        return new ProfitSummary(
                marketValue.flatMap(mine -> other.marketValue.map(mine::plus)),
                remainingCost.plus(other.remainingCost),
                soldCost.plus(other.soldCost),
                realized.plus(other.realized),
                netDividend.plus(other.netDividend));
    }

    /** 평가손익. 평가액을 모르면 빈 값. */
    public Optional<Money> unrealized() {
        return marketValue.map(value -> value.minus(remainingCost));
    }

    /** 총손익 = 평가손익 + 실현손익 + 세후 배당. 평가액을 모르면 빈 값. */
    public Optional<Money> totalProfit() {
        return unrealized().map(value -> value.plus(realized).plus(netDividend));
    }

    /** 순투입원금 = 누적 매수 원가. */
    public Money investedPrincipal() {
        return remainingCost.plus(soldCost);
    }

    /** 단순 수익률. 투입원금이 없거나 평가액을 모르면 빈 값. */
    public Optional<BigDecimal> returnRate() {
        Money principal = investedPrincipal();
        return principal.isZero() ? Optional.empty() : totalProfit().map(profit -> profit.ratioTo(principal));
    }
}
