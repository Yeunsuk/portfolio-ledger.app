package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.port.IsinSymbolRepository;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIsinSymbolRepository implements IsinSymbolRepository {

    private final JdbcClient jdbc;

    JdbcIsinSymbolRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> findSymbol(String isin) {
        return jdbc.sql("SELECT symbol FROM isin_symbol WHERE isin = :isin")
                .param("isin", isin).query(String.class).optional();
    }

    @Override
    public void save(String isin, String symbol) {
        jdbc.sql("INSERT OR REPLACE INTO isin_symbol (isin, symbol) VALUES (:isin, :symbol)")
                .param("isin", isin).param("symbol", symbol).update();
    }
}
