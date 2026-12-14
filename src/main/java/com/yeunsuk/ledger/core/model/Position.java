package com.yeunsuk.ledger.core.model;

import java.util.Optional;

/**
 * 계좌 하나에 있는 종목 하나의 현황. 전량 매도한 종목도 실현손익과 배당을 보여주기 위해 남는다.
 *
 * @param local 거래 통화 기준 손익
 * @param krw   원화 기준 손익. 원가·실현·배당은 거래 당시 환율, 평가액은 현재 환율
 * @param unrealizedBreakdown 현재가나 환율을 모르면 빈 값
 */
public record Position(
        Holding holding,
        ProfitSummary local,
        ProfitSummary krw,
        Optional<FxBreakdown> unrealizedBreakdown,
        FxBreakdown realizedBreakdown) {
}
