package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcFxRateRepository implements FxRateRepository {

    private final JdbcClient jdbc;

    JdbcFxRateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<FxRate> findAll() {
        return jdbc.sql("SELECT * FROM fx_rate ORDER BY rate_date DESC, currency")
                .query(JdbcFxRateRepository::map).list();
    }

    @Override
    public List<FxRate> findLatest() {
        return jdbc.sql("""
                        SELECT * FROM fx_rate AS r
                        WHERE rate_date = (SELECT MAX(rate_date) FROM fx_rate WHERE currency = r.currency)
                        """)
                .query(JdbcFxRateRepository::map).list();
    }

    @Override
    public Optional<BigDecimal> rateOn(String currency, LocalDate date) {
        return jdbc.sql("SELECT * FROM fx_rate WHERE currency = :currency AND rate_date = :date")
                .param("currency", currency)
                .param("date", date.toString())
                .query(JdbcFxRateRepository::map).optional()
                .map(FxRate::rate);
    }

    @Override
    public void save(FxRate rate) {
        jdbc.sql("""
                        INSERT OR REPLACE INTO fx_rate (currency, rate_date, rate, source, recorded_at)
                        VALUES (:currency, :date, :rate, :source, :recordedAt)
                        """)
                .param("currency", rate.currency())
                .param("date", rate.date().toString())
                .param("rate", rate.rate().toPlainString())
                .param("source", rate.source().name())
                .param("recordedAt", rate.recordedAt().toString())
                .update();
    }

    @Override
    public void delete(String currency, LocalDate date) {
        jdbc.sql("DELETE FROM fx_rate WHERE currency = :currency AND rate_date = :date")
                .param("currency", currency)
                .param("date", date.toString())
                .update();
    }

    private static FxRate map(ResultSet rs, int rowNum) throws SQLException {
        return new FxRate(rs.getString("currency"), LocalDate.parse(rs.getString("rate_date")),
                new BigDecimal(rs.getString("rate")), QuoteSource.valueOf(rs.getString("source")),
                Instant.parse(rs.getString("recorded_at")));
    }
}
