package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 종목 하나의 세후 배당.
 *
 * @param total       누적 (거래 통화)
 * @param totalKrw    누적 (입금일 환율로 환산)
 * @param lastYear    최근 12개월 (거래 통화)
 * @param yieldOnCost 최근 12개월 배당 ÷ 현재 보유 원가 (거래 통화). 보유분이 없으면 빈 값
 */
public record DividendSummary(Money total, Money totalKrw, Money lastYear, Optional<BigDecimal> yieldOnCost) {
}
