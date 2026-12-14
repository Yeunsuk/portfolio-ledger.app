package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 유일한 원본 데이터 (DESIGN.md 5.1).
 *
 * @param quantity SPLIT은 분할로 늘어난 주식 수 (병합이면 음수)
 * @param amount   거래 통화 총액. 수수료·세금 제외, 배당은 세전, 입고는 원래 취득 원가
 * @param tax      세금. TAX_ADJUST는 추가 납부가 양수, 환급이 음수
 * @param fxRate   거래 당시 원화 환율. KRW 거래는 1, 입고는 원래 매수 당시 평균 환율
 * @param memo     없으면 null
 */
public record Transaction(
        long id,
        long accountId,
        LocalDate tradeDate,
        TransactionType type,
        String symbol,
        Market market,
        String currency,
        BigDecimal quantity,
        BigDecimal price,
        BigDecimal amount,
        BigDecimal fee,
        BigDecimal tax,
        BigDecimal fxRate,
        TransactionSource source,
        String sourceKey,
        String memo) {

    public Transaction {
        Objects.requireNonNull(tradeDate, "tradeDate");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(market, "market");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(quantity, "quantity");
        Objects.requireNonNull(price, "price");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(fee, "fee");
        Objects.requireNonNull(tax, "tax");
        Objects.requireNonNull(fxRate, "fxRate");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(sourceKey, "sourceKey");

        require(currency.equals(market.currency()), "시장과 거래 통화가 맞지 않습니다");
        require(fxRate.signum() > 0, "환율은 0보다 커야 합니다");
        require(!currency.equals(Money.KRW) || fxRate.compareTo(BigDecimal.ONE) == 0, "원화 거래의 환율은 1이어야 합니다");

        switch (type) {
            case BUY, SELL -> {
                require(quantity.signum() > 0, "매수·매도 수량은 0보다 커야 합니다");
                requireNonNegativeAmounts(amount, fee, tax);
                require(type == TransactionType.SELL || tax.signum() == 0, "매수 비용은 tax가 아니라 fee에 기록해야 합니다");
            }
            case DIVIDEND -> {
                requireNonNegativeAmounts(amount, fee, tax);
                require(fee.signum() == 0, "배당에서 차감된 금액은 fee가 아니라 tax에 기록해야 합니다");
            }
            case SPLIT -> {
                require(quantity.signum() != 0, "액면분할 수량은 0일 수 없습니다");
                require(amount.signum() == 0 && fee.signum() == 0 && tax.signum() == 0, "액면분할의 금액은 0이어야 합니다");
            }
            case TRANSFER_IN -> {
                require(quantity.signum() > 0, "입고 수량은 0보다 커야 합니다");
                requireNonNegativeAmounts(amount, fee, tax);
                require(tax.signum() == 0, "입고 비용은 tax가 아니라 fee에 기록해야 합니다");
            }
            case TRANSFER_OUT -> {
                require(quantity.signum() > 0, "출고 수량은 0보다 커야 합니다");
                require(fee.signum() == 0 && tax.signum() == 0, "출고 비용은 FEE 거래로 따로 기록해야 합니다");
            }
            case FEE -> {
                require(fee.signum() > 0, "수수료 거래의 fee는 0보다 커야 합니다");
                require(amount.signum() == 0 && tax.signum() == 0, "수수료 거래는 fee에만 금액을 기록해야 합니다");
            }
            case TAX_ADJUST -> {
                require(tax.signum() != 0, "세금 조정의 tax는 0일 수 없습니다");
                require(amount.signum() == 0 && fee.signum() == 0, "세금 조정은 tax에만 금액을 기록해야 합니다");
            }
        }
    }

    public InstrumentKey instrument() {
        return new InstrumentKey(market, symbol);
    }

    public Transaction withSourceKey(String newSourceKey) {
        return new Transaction(id, accountId, tradeDate, type, symbol, market, currency, quantity, price, amount, fee,
                tax, fxRate, source, newSourceKey, memo);
    }

    /** 수수료를 더한 취득 원가 (매수, 입고). */
    public Money grossCost() {
        return money(amount.add(fee));
    }

    /** 수수료와 세금을 뺀 실수령액 (매도 대금, 세후 배당). FEE와 TAX_ADJUST는 나간 돈이 음수로 나온다. */
    public Money netProceeds() {
        return money(amount.subtract(fee).subtract(tax));
    }

    private Money money(BigDecimal value) {
        return new Money(value, currency);
    }

    private static void requireNonNegativeAmounts(BigDecimal amount, BigDecimal fee, BigDecimal tax) {
        require(amount.signum() >= 0 && fee.signum() >= 0 && tax.signum() >= 0, "금액·수수료·세금은 음수일 수 없습니다");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
