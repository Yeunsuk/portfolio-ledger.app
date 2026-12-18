package com.yeunsuk.ledger.core.model;

/**
 * 한 해의 배당을 세전·세금·세후로 나눈 값 (원화, 입금일 환율).
 *
 * @param grossKrw        세전 배당. 추정 세금을 더한 값이다
 * @param taxKrw          원천징수 세금. 추정분을 포함한다
 * @param estimatedTaxKrw taxKrw 중 추정한 부분. 증권사 파일에 세후 금액만 있는 해외 배당이다
 * @param netKrw          세후 배당 (실제 입금액)
 */
public record DividendYear(Money grossKrw, Money taxKrw, Money estimatedTaxKrw, Money netKrw) {

    public boolean hasEstimate() {
        return !estimatedTaxKrw.isZero();
    }
}
