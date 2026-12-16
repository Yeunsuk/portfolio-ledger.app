package com.yeunsuk.ledger.adapter.persistence;

import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 실제 DB에 질의가 되는지 확인한다. 상태 확인 요청은 화면 요청이 아니라서 늘 실제 DB를 본다. */
@Component("db")
class LedgerDbHealth extends AbstractHealthIndicator {

    private final JdbcClient jdbc;

    LedgerDbHealth(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        jdbc.sql("SELECT 1").query(Integer.class).single();
        builder.up().withDetail("database", "SQLite");
    }
}
