package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * 현금 흐름 집계.
 *
 * @param deposits     누적 입금액
 * @param interest     세후 예탁금이용료. 총손익에 더한다
 * @param exchanges    환전 기록, 최근 것부터
 * @param exchangeGain 환전한 달러를 모두 지금 환율로 본 손익. 종목의 환차손익과 겹치므로 총손익에 더하지 않는다.
 *                     현재 환율을 모르면 빈 값
 */
public record CashReport(Money deposits, Money interest, List<Exchange> exchanges, Optional<Money> exchangeGain) {

    /**
     * 환전 한 번.
     *
     * @param rate 환전할 때의 환율 (원화 ÷ 달러)
     * @param gain 받은 달러 × 현재 환율 − 쓴 원화
     */
    public record Exchange(CashFlow flow, BigDecimal rate, Optional<Money> gain) {
    }

    public CashReport {
        exchanges = List.copyOf(exchanges);
    }
}
