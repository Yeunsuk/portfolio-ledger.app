package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.port.AccountRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAccountRepository implements AccountRepository {

    private final JdbcClient jdbc;

    JdbcAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Account> findAll() {
        return jdbc.sql("SELECT * FROM account ORDER BY id").query(JdbcAccountRepository::map).list();
    }

    @Override
    public Account getDefault() {
        return jdbc.sql("SELECT * FROM account WHERE is_default = 1").query(JdbcAccountRepository::map).single();
    }

    private static Account map(ResultSet rs, int rowNum) throws SQLException {
        return new Account(rs.getLong("id"), rs.getString("broker"), AccountType.valueOf(rs.getString("type")),
                rs.getString("display_name"), rs.getBoolean("is_default"));
    }
}
