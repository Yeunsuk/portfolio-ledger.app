package com.yeunsuk.ledger.core.model;

import java.util.List;

/** @param total 모든 계좌의 합계 (원화) */
public record Portfolio(List<AccountPortfolio> accounts, ProfitSummary total) {

    public Portfolio {
        accounts = List.copyOf(accounts);
    }
}
