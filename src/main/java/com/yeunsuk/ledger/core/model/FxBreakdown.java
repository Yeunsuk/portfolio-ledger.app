package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;

/** 원화 손익을 주가 손익과 환차손익으로 나눈 값. */
public record FxBreakdown(Money priceGain, Money fxGain) {

    public static final FxBreakdown ZERO = new FxBreakdown(Money.zero(Money.KRW), Money.zero(Money.KRW));

    /**
     * 환차손익 = 원가 × (환율 − 매수 당시 평균 환율) = 원가 × 환율 − 원화 원가.
     * 평균 환율을 나눗셈으로 구하지 않아 두 값의 합이 원화 손익과 정확히 일치한다.
     *
     * @param profit  거래 통화 손익
     * @param fxRate  평가손익은 현재 환율, 실현손익은 매도일 환율
     */
    public static FxBreakdown of(Money profit, Money cost, Money costKrw, BigDecimal fxRate) {
        return new FxBreakdown(profit.toKrw(fxRate), cost.toKrw(fxRate).minus(costKrw));
    }

    public FxBreakdown plus(FxBreakdown other) {
        return new FxBreakdown(priceGain.plus(other.priceGain), fxGain.plus(other.fxGain));
    }

    public Money total() {
        return priceGain.plus(fxGain);
    }
}
