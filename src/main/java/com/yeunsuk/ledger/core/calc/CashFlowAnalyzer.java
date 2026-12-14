package com.yeunsuk.ledger.core.calc;

import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.CashReport;
import com.yeunsuk.ledger.core.model.Money;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 입금, 환전, 예탁금이용료를 집계한다 (DESIGN.md 6장). */
public final class CashFlowAnalyzer {

    /** @param usdRate 현재 달러 환율. 모르면 빈 값 */
    public CashReport analyze(Collection<CashFlow> flows, Optional<BigDecimal> usdRate) {
        List<CashReport.Exchange> exchanges = flows.stream()
                .filter(flow -> flow.type() == CashFlowType.EXCHANGE)
                .sorted(Comparator.comparing(CashFlow::date).thenComparing(CashFlow::id).reversed())
                .map(flow -> new CashReport.Exchange(flow,
                        flow.amountKrw().divide(flow.usd(), Money.PRECISION),
                        usdRate.map(rate -> new Money(flow.usd().multiply(rate), Money.KRW).minus(flow.netKrw()))))
                .toList();
        Optional<Money> gain = usdRate.map(rate -> exchanges.stream()
                .map(exchange -> exchange.gain().orElseThrow())
                .reduce(Money.zero(Money.KRW), Money::plus));
        return new CashReport(sum(flows, CashFlowType.DEPOSIT), sum(flows, CashFlowType.INTEREST), exchanges, gain);
    }

    private static Money sum(Collection<CashFlow> flows, CashFlowType type) {
        return flows.stream().filter(flow -> flow.type() == type)
                .map(CashFlow::netKrw).reduce(Money.zero(Money.KRW), Money::plus);
    }
}
