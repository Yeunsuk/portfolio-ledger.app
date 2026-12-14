package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 한 통화로 표시한 손익 요약. 종목·계좌·전체 합계에 같은 형태를 쓴다.
 *
 * @param marketValue   평가액
 * @param remainingCost 남은 원가
 * @param soldCost      지금까지 매도로 차감된 원가
 * @param realized      실현손익
 * @param netDividend   누적 세후 배당
 */
public record ProfitSummary(
        Money marketValue,
        Money remainingCost,
        Money soldCost,
        Money realized,
        Money netDividend) {

    public static ProfitSummary zero(String currency) {
        Money zero = Money.zero(currency);
        return new ProfitSummary(zero, zero, zero, zero, zero);
    }

    public ProfitSummary plus(ProfitSummary other) {
        return new ProfitSummary(
                marketValue.plus(other.marketValue),
                remainingCost.plus(other.remainingCost),
                soldCost.plus(other.soldCost),
                realized.plus(other.realized),
                netDividend.plus(other.netDividend));
    }

    /** 평가손익. */
    public Money unrealized() {
        return marketValue.minus(remainingCost);
    }

    /** 총손익 = 평가손익 + 실현손익 + 세후 배당. */
    public Money totalProfit() {
        return unrealized().plus(realized).plus(netDividend);
    }

    /** 순투입원금 = 누적 매수 원가. */
    public Money investedPrincipal() {
        return remainingCost.plus(soldCost);
    }

    /** 단순 수익률. 투입원금이 없으면 빈 값. */
    public Optional<BigDecimal> returnRate() {
        Money principal = investedPrincipal();
        return principal.isZero() ? Optional.empty() : Optional.of(totalProfit().ratioTo(principal));
    }
}
