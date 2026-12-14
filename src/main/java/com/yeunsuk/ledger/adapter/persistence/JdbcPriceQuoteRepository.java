package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcPriceQuoteRepository implements PriceQuoteRepository {

    private final JdbcClient jdbc;

    JdbcPriceQuoteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PriceQuote> findLatest() {
        return jdbc.sql("""
                        SELECT * FROM price_quote AS q
                        WHERE quote_date = (SELECT MAX(quote_date) FROM price_quote
                                            WHERE market = q.market AND symbol = q.symbol)
                        ORDER BY market, symbol
                        """)
                .query((rs, rowNum) -> new PriceQuote(
                        new InstrumentKey(Market.valueOf(rs.getString("market")), rs.getString("symbol")),
                        LocalDate.parse(rs.getString("quote_date")), new BigDecimal(rs.getString("price")),
                        QuoteSource.valueOf(rs.getString("source")), Instant.parse(rs.getString("recorded_at"))))
                .list();
    }

    @Override
    @Transactional
    public void saveAll(Collection<PriceQuote> quotes) {
        for (PriceQuote quote : quotes) {
            jdbc.sql("""
                            INSERT OR REPLACE INTO price_quote
                                (market, symbol, quote_date, price, source, recorded_at)
                            VALUES (:market, :symbol, :date, :price, :source, :recordedAt)
                            """)
                    .param("market", quote.instrument().market().name())
                    .param("symbol", quote.instrument().symbol())
                    .param("date", quote.date().toString())
                    .param("price", quote.price().toPlainString())
                    .param("source", quote.source().name())
                    .param("recordedAt", quote.recordedAt().toString())
                    .update();
        }
    }

    @Override
    public void delete(InstrumentKey instrument, LocalDate date) {
        jdbc.sql("DELETE FROM price_quote WHERE market = :market AND symbol = :symbol AND quote_date = :date")
                .param("market", instrument.market().name())
                .param("symbol", instrument.symbol())
                .param("date", date.toString())
                .update();
    }
}
