package com.yeunsuk.ledger.adapter.persistence;

import static com.yeunsuk.ledger.core.TestTransactions.JNJ;
import static com.yeunsuk.ledger.core.TestTransactions.MAIN;
import static com.yeunsuk.ledger.core.TestTransactions.SAMSUNG;
import static com.yeunsuk.ledger.core.TestTransactions.buy;
import static com.yeunsuk.ledger.core.TestTransactions.dec;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.ImportBatch;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** 빈 DB에 Flyway 마이그레이션을 적용한 실제 SQLite 파일로 확인한다. */
@SpringBootTest
@Transactional
class PersistenceTest {

    private static final Instant RECORDED_AT = Instant.parse("2025-03-03T01:02:03Z");

    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private ImportBatchRepository batches;
    @Autowired
    private PriceQuoteRepository prices;
    @Autowired
    private FxRateRepository fxRates;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void 처음_실행하면_기본_계좌가_하나_있다() {
        Account expected = new Account(1, "NH", AccountType.BROKERAGE, "나무-위탁", true);

        assertThat(accounts.findAll()).containsExactly(expected);
        assertThat(accounts.getDefault()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0.1", "0.30000000000000004", "1.10", "0.000000000000000001",
            "12345678901234567890.123456789012345678", "9007199254740993"})
    void 부동소수로_깨지는_값도_TEXT로_그대로_왕복한다(String value) {
        long id = insert(buy(0, MAIN, "2025-01-02", JNJ, value, value, value, value, value));

        Transaction found = transactions.findById(id).orElseThrow();
        // isEqualTo는 소수 자릿수까지 비교한다
        assertThat(found.quantity()).isEqualTo(dec(value));
        assertThat(found.price()).isEqualTo(dec(value));
        assertThat(found.amount()).isEqualTo(dec(value));
        assertThat(found.fee()).isEqualTo(dec(value));
        assertThat(found.fxRate()).isEqualTo(dec(value));
        assertThat(jdbc.sql("SELECT typeof(amount) || ':' || amount FROM ledger_transaction WHERE id = :id")
                .param("id", id).query(String.class).single()).isEqualTo("text:" + value);
    }

    @Test
    void 읽어서_더해도_부동소수_오차가_없다() {
        insert(buy(1, MAIN, "2025-01-02", JNJ, "1", "0.1", "0.1", "0", "1300"));
        insert(buy(2, MAIN, "2025-01-02", JNJ, "1", "0.2", "0.2", "0", "1300"));

        assertThat(transactions.findAll().stream().map(Transaction::amount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("0.3");
    }

    @Test
    void 모든_필드를_그대로_저장하고_거래일_순으로_읽는다() {
        Transaction later = buy(1, MAIN, "2025-02-03", SAMSUNG, "10", "70000", "700000", "100", "1");
        Transaction earlier = buy(2, MAIN, "2025-01-02", JNJ, "1.5", "50", "75", "1", "1300.5");
        long laterId = insert(later);
        long earlierId = insert(earlier);

        assertThat(transactions.findAll()).containsExactly(withId(earlier, earlierId), withId(later, laterId));
    }

    @Test
    void sourceKey가_같은_거래는_두_번_저장하지_않는다() {
        Transaction transaction = buy(1, MAIN, "2025-01-02", JNJ, "1", "50", "50", "0", "1300");

        assertThat(transactions.insertIfAbsent(transaction, null)).isPresent();
        assertThat(transactions.insertIfAbsent(transaction, null)).isEmpty();
        assertThat(transactions.findAll()).hasSize(1);
    }

    @Test
    void 거래를_고쳐도_계좌와_출처와_sourceKey는_그대로다() {
        Transaction original = buy(1, MAIN, "2025-01-02", JNJ, "1", "50", "50", "0", "1300");
        long id = insert(original);

        transactions.update(new Transaction(id, 99, original.tradeDate(), original.type(), original.symbol(),
                original.market(), original.currency(), dec("2"), dec("50"), dec("100"), dec("0"), dec("0"),
                dec("1300"), TransactionSource.FILE, "changed", "고침"));

        Transaction found = transactions.findById(id).orElseThrow();
        assertThat(found.quantity()).isEqualByComparingTo("2");
        assertThat(found.memo()).isEqualTo("고침");
        assertThat(found.accountId()).isEqualTo(original.accountId());
        assertThat(found.source()).isEqualTo(original.source());
        assertThat(found.sourceKey()).isEqualTo(original.sourceKey());
    }

    @Test
    void 없는_거래를_고치면_예외가_난다() {
        assertThatThrownBy(() -> transactions.update(
                buy(404, MAIN, "2025-01-02", JNJ, "1", "50", "50", "0", "1300")))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void 거래를_삭제한다() {
        long id = insert(buy(1, MAIN, "2025-01-02", JNJ, "1", "50", "50", "0", "1300"));

        transactions.delete(id);

        assertThat(transactions.findById(id)).isEmpty();
    }

    @Test
    void 없는_계좌의_거래는_외래키로_막는다() {
        Account missing = new Account(99, "NH", AccountType.ISA, "없음", false);

        assertThatThrownBy(() -> insert(buy(1, missing, "2025-01-02", JNJ, "1", "50", "50", "0", "1300")))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void 가져오기_기록을_저장하고_읽는다() {
        Instant at = Instant.parse("2025-01-02T03:04:05.123456789Z");

        long id = batches.insert(new ImportBatch(0, "sample.csv", at, 3, "standard"));

        assertThat(batches.findAll()).containsExactly(new ImportBatch(id, "sample.csv", at, 3, "standard"));
    }

    private long insert(Transaction transaction) {
        return transactions.insertIfAbsent(transaction, null).orElseThrow();
    }

    private static Transaction withId(Transaction t, long id) {
        return new Transaction(id, t.accountId(), t.tradeDate(), t.type(), t.symbol(), t.market(), t.currency(),
                t.quantity(), t.price(), t.amount(), t.fee(), t.tax(), t.fxRate(), t.source(), t.sourceKey(),
                t.memo());
    }

    @Test
    void 종목마다_가장_최근_현재가만_읽고_같은_날짜는_덮어쓴다() {
        prices.saveAll(List.of(price(JNJ, "2025-03-02", "57.1234"), price(JNJ, "2025-03-01", "60"),
                price(SAMSUNG, "2025-01-01", "70000")));
        prices.saveAll(List.of(price(JNJ, "2025-03-02", "58.10")));

        assertThat(prices.findLatest()).containsExactlyInAnyOrder(
                price(SAMSUNG, "2025-01-01", "70000"), price(JNJ, "2025-03-02", "58.10"));

        prices.delete(JNJ, LocalDate.parse("2025-03-02"));
        assertThat(prices.findLatest()).contains(price(JNJ, "2025-03-01", "60"));
    }

    @Test
    void 환율은_정확히_그_날짜의_값만_찾는다() {
        fxRates.save(fx("2025-03-03", "1450.35"));
        fxRates.save(fx("2025-03-01", "1400"));

        assertThat(fxRates.rateOn("USD", LocalDate.parse("2025-03-01"))).contains(dec("1400"));
        assertThat(fxRates.rateOn("USD", LocalDate.parse("2025-03-02"))).isEmpty();
        assertThat(fxRates.findLatest()).containsExactly(fx("2025-03-03", "1450.35"));

        fxRates.delete("USD", LocalDate.parse("2025-03-03"));
        assertThat(fxRates.findAll()).containsExactly(fx("2025-03-01", "1400"));
    }

    @Test
    void 계좌를_추가하고_이름을_바꿔도_기본_계좌는_그대로다() {
        long added = accounts.add("KIS", AccountType.ISA, "ISA 계좌");
        accounts.rename(added, "중개형 ISA");

        assertThat(accounts.findAll()).contains(new Account(added, "KIS", AccountType.ISA, "중개형 ISA", false));
        assertThat(accounts.getDefault().id()).isEqualTo(1);
        assertThatThrownBy(() -> accounts.rename(999, "없음")).isInstanceOf(NoSuchElementException.class);
    }

    private static PriceQuote price(InstrumentKey instrument, String date, String price) {
        return new PriceQuote(instrument, LocalDate.parse(date), dec(price), QuoteSource.MANUAL, RECORDED_AT);
    }

    private static FxRate fx(String date, String rate) {
        return new FxRate("USD", LocalDate.parse(date), dec(rate), QuoteSource.MANUAL, RECORDED_AT);
    }
}
