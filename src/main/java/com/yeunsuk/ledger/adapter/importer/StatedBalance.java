package com.yeunsuk.ledger.adapter.importer;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 증권사 파일이 알려 주는 예수금. 그 통화가 움직인 마지막 행의 "거래후" 잔액이다.
 *
 * @param date     그 행의 거래일
 * @param currency KRW 또는 USD
 */
public record StatedBalance(LocalDate date, String currency, BigDecimal amount) {
}
