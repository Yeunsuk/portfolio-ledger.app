package com.yeunsuk.ledger.core.model;

import java.util.Objects;

public record Account(long id, String broker, AccountType type, String displayName, boolean isDefault) {

    public Account {
        Objects.requireNonNull(broker, "broker");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(displayName, "displayName");
    }
}
