package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTransactionRepository implements TransactionRepository {

    private final JdbcClient jdbc;

    JdbcTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Transaction> findAll() {
        return jdbc.sql("SELECT * FROM ledger_transaction ORDER BY trade_date, id")
                .query(JdbcTransactionRepository::map)
                .list();
    }

    @Override
    public Optional<Transaction> findById(long id) {
        return jdbc.sql("SELECT * FROM ledger_transaction WHERE id = :id")
                .param("id", id)
                .query(JdbcTransactionRepository::map)
                .optional();
    }

    @Override
    public Set<String> findSourceKeys(long accountId) {
        return jdbc.sql("SELECT source_key FROM ledger_transaction WHERE account_id = :accountId")
                .param("accountId", accountId)
                .query(String.class)
                .set();
    }

    @Override
    public Optional<Long> insertIfAbsent(Transaction transaction, Long importBatchId) {
        return jdbc.sql("""
                        INSERT INTO ledger_transaction (account_id, trade_date, type, symbol, market, currency,
                            quantity, price, amount, fee, tax, fx_rate, memo, source, source_key, import_batch_id)
                        VALUES (:accountId, :tradeDate, :type, :symbol, :market, :currency,
                            :quantity, :price, :amount, :fee, :tax, :fxRate, :memo, :source, :sourceKey, :importBatchId)
                        ON CONFLICT (source_key) DO NOTHING
                        RETURNING id
                        """)
                .params(contentOf(transaction))
                .param("accountId", transaction.accountId())
                .param("source", transaction.source().name())
                .param("sourceKey", transaction.sourceKey())
                .param("importBatchId", importBatchId)
                .query(Long.class)
                .optional();
    }

    @Override
    public void update(Transaction transaction) {
        int updated = jdbc.sql("""
                        UPDATE ledger_transaction
                        SET trade_date = :tradeDate, type = :type, symbol = :symbol, market = :market,
                            currency = :currency, quantity = :quantity, price = :price, amount = :amount,
                            fee = :fee, tax = :tax, fx_rate = :fxRate, memo = :memo
                        WHERE id = :id
                        """)
                .params(contentOf(transaction))
                .param("id", transaction.id())
                .update();
        if (updated == 0) {
            throw new NoSuchElementException("거래를 찾을 수 없습니다: id=" + transaction.id());
        }
    }

    @Override
    public void delete(long id) {
        jdbc.sql("DELETE FROM ledger_transaction WHERE id = :id").param("id", id).update();
    }

    @Override
    public int deleteByImportBatch(long importBatchId) {
        return jdbc.sql("DELETE FROM ledger_transaction WHERE import_batch_id = :importBatchId")
                .param("importBatchId", importBatchId)
                .update();
    }

    /** 저장과 수정에 공통인 컬럼. 숫자는 toPlainString으로 쓴다. */
    private static Map<String, Object> contentOf(Transaction transaction) {
        Map<String, Object> params = new HashMap<>(); // memo가 null일 수 있다
        params.put("tradeDate", transaction.tradeDate().toString());
        params.put("type", transaction.type().name());
        params.put("symbol", transaction.symbol());
        params.put("market", transaction.market().name());
        params.put("currency", transaction.currency());
        params.put("quantity", transaction.quantity().toPlainString());
        params.put("price", transaction.price().toPlainString());
        params.put("amount", transaction.amount().toPlainString());
        params.put("fee", transaction.fee().toPlainString());
        params.put("tax", transaction.tax().toPlainString());
        params.put("fxRate", transaction.fxRate().toPlainString());
        params.put("memo", transaction.memo());
        return params;
    }

    private static Transaction map(ResultSet rs, int rowNum) throws SQLException {
        return new Transaction(
                rs.getLong("id"),
                rs.getLong("account_id"),
                LocalDate.parse(rs.getString("trade_date")),
                TransactionType.valueOf(rs.getString("type")),
                rs.getString("symbol"),
                Market.valueOf(rs.getString("market")),
                rs.getString("currency"),
                decimal(rs, "quantity"),
                decimal(rs, "price"),
                decimal(rs, "amount"),
                decimal(rs, "fee"),
                decimal(rs, "tax"),
                decimal(rs, "fx_rate"),
                TransactionSource.valueOf(rs.getString("source")),
                rs.getString("source_key"),
                rs.getString("memo"));
    }

    /** 드라이버의 숫자 변환에 기대지 않고 저장한 문자열에서 바로 만든다. */
    private static BigDecimal decimal(ResultSet rs, String column) throws SQLException {
        return new BigDecimal(rs.getString(column));
    }
}
