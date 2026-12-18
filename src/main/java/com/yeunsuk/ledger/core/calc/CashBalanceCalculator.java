package com.yeunsuk.ledger.core.calc;

import com.yeunsuk.ledger.core.model.CashBalance;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

/**
 * 원장으로 예수금을 계산한다 (DESIGN.md 6장). 증권사 파일의 "거래후예수금"과 같은 규칙이다.
 *
 * <ul>
 *   <li>입금은 원화가 늘고, 환전은 원화가 줄고 달러가 는다.</li>
 *   <li>예탁금이용료는 받은 통화로 는다. 달러 이용료는 세전 달러 금액이 들어온다
 *       (세금은 원화로 적혀 있지만 예수금에서 빠지지 않는다).</li>
 *   <li>매수는 수수료를 더한 금액만큼 줄고, 매도·배당은 수수료·세금을 뺀 금액만큼 는다.
 *       수수료·세금 조정은 그 금액만큼 줄거나(환급이면) 는다.</li>
 *   <li>액면분할, 입고, 출고는 돈이 움직이지 않는다.</li>
 * </ul>
 */
public final class CashBalanceCalculator {

    /**
     * @param accountId 이 계좌만 계산한다. 빈 값이면 모든 계좌
     * @param asOf      이 날짜까지(포함)의 기록만 쓴다
     */
    public CashBalance balance(Collection<Transaction> transactions, Collection<CashFlow> flows,
            Long accountId, LocalDate asOf) {
        CashBalance balance = CashBalance.zero();
        for (CashFlow flow : flows) {
            if (included(flow.accountId(), flow.date(), accountId, asOf)) {
                balance = apply(balance, flow);
            }
        }
        for (Transaction transaction : transactions) {
            if (included(transaction.accountId(), transaction.tradeDate(), accountId, asOf)) {
                balance = balance.plusMoney(change(transaction));
            }
        }
        return balance;
    }

    public CashBalance balance(Collection<Transaction> transactions, Collection<CashFlow> flows, LocalDate asOf) {
        return balance(transactions, flows, null, asOf);
    }

    private static boolean included(long ownAccount, LocalDate date, Long accountId, LocalDate asOf) {
        return (accountId == null || accountId == ownAccount) && !date.isAfter(asOf);
    }

    private static CashBalance apply(CashBalance balance, CashFlow flow) {
        return switch (flow.type()) {
            case DEPOSIT -> balance.plusMoney(new Money(flow.amountKrw(), Money.KRW));
            case EXCHANGE -> balance.plusMoney(new Money(flow.amountKrw().negate(), Money.KRW))
                    .plusMoney(new Money(flow.usd(), CashBalance.USD));
            case INTEREST -> flow.usd().signum() > 0
                    ? balance.plusMoney(new Money(flow.usd(), CashBalance.USD))
                    : balance.plusMoney(flow.netKrw());
        };
    }

    private static Money change(Transaction transaction) {
        return switch (transaction.type()) {
            case BUY -> transaction.grossCost().times(BigDecimal.ONE.negate());
            case SELL, DIVIDEND, FEE, TAX_ADJUST -> transaction.netProceeds();
            case SPLIT, TRANSFER_IN, TRANSFER_OUT -> Money.zero(transaction.currency());
        };
    }
}
