package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.port.CashFlowRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCashFlowRepository implements CashFlowRepository {

    private final JdbcClient jdbc;

    JdbcCashFlowRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CashFlow> findAll() {
        return jdbc.sql("SELECT * FROM cash_flow ORDER BY flow_date, id")
                .query((rs, rowNum) -> new CashFlow(rs.getLong("id"), rs.getLong("account_id"),
                        LocalDate.parse(rs.getString("flow_date")), CashFlowType.valueOf(rs.getString("type")),
                        new BigDecimal(rs.getString("amount_krw")), new BigDecimal(rs.getString("tax_krw")),
                        new BigDecimal(rs.getString("usd")), rs.getString("source_key")))
                .list();
    }

    @Override
    public Set<String> findSourceKeys(long accountId) {
        return jdbc.sql("SELECT source_key FROM cash_flow WHERE account_id = :accountId")
                .param("accountId", accountId).query(String.class).set();
    }

    @Override
    public void insert(CashFlow flow, long importBatchId) {
        jdbc.sql("""
                        INSERT INTO cash_flow
                            (account_id, flow_date, type, amount_krw, tax_krw, usd, source_key, import_batch_id)
                        VALUES (:accountId, :date, :type, :amount, :tax, :usd, :sourceKey, :batchId)
                        """)
                .param("accountId", flow.accountId())
                .param("date", flow.date().toString())
                .param("type", flow.type().name())
                .param("amount", flow.amountKrw().toPlainString())
                .param("tax", flow.taxKrw().toPlainString())
                .param("usd", flow.usd().toPlainString())
                .param("sourceKey", flow.sourceKey())
                .param("batchId", importBatchId)
                .update();
    }

    @Override
    public int fillInterestUsd(long accountId, String sourceKey, BigDecimal usd) {
        return jdbc.sql("""
                        UPDATE cash_flow SET usd = :usd
                        WHERE account_id = :accountId AND source_key = :sourceKey
                          AND type = 'INTEREST' AND CAST(usd AS REAL) = 0
                        """)
                .param("usd", usd.toPlainString())
                .param("accountId", accountId)
                .param("sourceKey", sourceKey)
                .update();
    }

    @Override
    public int deleteByImportBatch(long importBatchId) {
        return jdbc.sql("DELETE FROM cash_flow WHERE import_batch_id = :batchId")
                .param("batchId", importBatchId).update();
    }
}
