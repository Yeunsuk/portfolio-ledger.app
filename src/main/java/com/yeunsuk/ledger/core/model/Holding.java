package com.yeunsuk.ledger.core.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * 이동평균법으로 추적하는 보유분. 거래 통화 원가와 원화 원가를 함께 들고 있다.
 *
 * @param cost    남은 원가 (거래 통화)
 * @param costKrw 남은 원가 (원화, 매수 당시 환율)
 */
public record Holding(InstrumentKey instrument, BigDecimal quantity, Money cost, Money costKrw) {

    public Holding {
        Objects.requireNonNull(instrument, "instrument");
        if (quantity.signum() < 0) {
            throw new IllegalArgumentException("보유 수량은 음수일 수 없습니다");
        }
        if (!cost.currency().equals(instrument.currency()) || !costKrw.currency().equals(Money.KRW)) {
            throw new IllegalArgumentException("원가의 통화가 맞지 않습니다");
        }
        quantity = quantity.stripTrailingZeros();
    }

    public static Holding empty(InstrumentKey instrument) {
        return new Holding(instrument, BigDecimal.ZERO, Money.zero(instrument.currency()), Money.zero(Money.KRW));
    }

    /** 매수 또는 입고 후 보유분. */
    public Holding add(BigDecimal addedQuantity, Money paid, BigDecimal fxRate) {
        return new Holding(instrument, quantity.add(addedQuantity), cost.plus(paid), costKrw.plus(paid.toKrw(fxRate)));
    }

    /** 매도 또는 출고 후 보유분. 두 원가를 나간 수량의 비율만큼 차감한다. */
    public Holding remove(BigDecimal removedQuantity) {
        if (removedQuantity.compareTo(quantity) > 0) {
            throw new IllegalArgumentException("보유 수량보다 많이 매도하거나 출고했습니다: " + instrument.symbol());
        }
        if (removedQuantity.compareTo(quantity) == 0) {
            return empty(instrument); // 나눗셈 오차가 남지 않게 한다
        }
        return new Holding(instrument, quantity.subtract(removedQuantity),
                cost.minus(cost.times(removedQuantity).dividedBy(quantity)),
                costKrw.minus(costKrw.times(removedQuantity).dividedBy(quantity)));
    }

    public Holding split(BigDecimal addedQuantity) {
        BigDecimal after = quantity.add(addedQuantity);
        if (quantity.signum() == 0 || after.signum() <= 0) {
            throw new IllegalArgumentException("액면분할을 적용할 보유분이 없습니다: " + instrument.symbol());
        }
        return new Holding(instrument, after, cost, costKrw);
    }

    public boolean isEmpty() {
        return quantity.signum() == 0;
    }

    /** 평균단가 (거래 통화). 보유분이 없으면 빈 값. */
    public Optional<Money> averagePrice() {
        return isEmpty() ? Optional.empty() : Optional.of(cost.dividedBy(quantity));
    }

    /** 매수 당시 평균 환율. 원가가 0이면 빈 값. */
    public Optional<BigDecimal> averageFxRate() {
        return cost.isZero()
                ? Optional.empty()
                : Optional.of(costKrw.amount().divide(cost.amount(), Money.PRECISION));
    }
}
