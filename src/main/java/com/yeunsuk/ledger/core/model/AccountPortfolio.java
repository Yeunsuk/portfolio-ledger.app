package com.yeunsuk.ledger.core.model;

import java.util.List;

/** @param total 계좌 합계 (원화) */
public record AccountPortfolio(Account account, List<Position> positions, ProfitSummary total) {

    public AccountPortfolio {
        positions = List.copyOf(positions);
    }
}
