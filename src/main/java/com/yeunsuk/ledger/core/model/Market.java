package com.yeunsuk.ledger.core.model;

public enum Market {
    KR(Money.KRW),
    US("USD");

    private final String currency;

    Market(String currency) {
        this.currency = currency;
    }

    public String currency() {
        return currency;
    }
}
