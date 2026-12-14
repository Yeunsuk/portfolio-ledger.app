package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.port.AccountRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.NoSuchElementException;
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

    @Override
    public long add(String broker, AccountType type, String displayName) {
        return jdbc.sql("""
                        INSERT INTO account (broker, type, display_name, is_default)
                        VALUES (:broker, :type, :displayName, 0)
                        RETURNING id
                        """)
                .param("broker", broker)
                .param("type", type.name())
                .param("displayName", displayName)
                .query(Long.class)
                .single();
    }

    @Override
    public void rename(long id, String displayName) {
        int updated = jdbc.sql("UPDATE account SET display_name = :displayName WHERE id = :id")
                .param("displayName", displayName)
                .param("id", id)
                .update();
        if (updated == 0) {
            throw new NoSuchElementException("계좌를 찾을 수 없습니다: id=" + id);
        }
    }

    private static Account map(ResultSet rs, int rowNum) throws SQLException {
        return new Account(rs.getLong("id"), rs.getString("broker"), AccountType.valueOf(rs.getString("type")),
                rs.getString("display_name"), rs.getBoolean("is_default"));
    }
}
