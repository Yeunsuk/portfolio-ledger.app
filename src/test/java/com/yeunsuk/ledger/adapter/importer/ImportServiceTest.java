package com.yeunsuk.ledger.adapter.importer;

import static org.assertj.core.api.Assertions.assertThat;

import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.core.calc.PortfolioCalculator;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.MarketSnapshot;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ImportServiceTest {

    private static final String HEADER = "tradeDate,type,symbol,market,quantity,price,amount,fee,tax,fxRate\n";
    private static final String JAN = "2025-01-02,BUY,JNJ,US,10,50,500,1,0,1300\n";
    // 같은 날 같은 값으로 두 번 체결된 매수
    private static final String FEB_TWICE = """
            2025-02-03,BUY,005930,KR,10,70000,700000,100,0,
            2025-02-03,BUY,005930,KR,10,70000,700000,100,0,
            """;
    private static final String MAR = "2025-03-04,DIVIDEND,JNJ,US,0,,10,0,1.5,1380\n";

    @Autowired
    private ImportService imports;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private ImportBatchRepository batches;
    @Autowired
    private AccountRepository accounts;

    @Test
    void 같은_파일을_두_번_올려도_거래_수가_같다() {
        String file = HEADER + JAN + FEB_TWICE + MAR;

        assertThat(upload(file).saved()).isEqualTo(4);
        ImportPreview again = preview(file);

        assertThat(again.count(Status.DUPLICATE)).isEqualTo(4);
        assertThat(imports.confirm(again)).isEqualTo(new ImportResult(Optional.empty(), 0, 4, 0, 0));
        assertThat(transactions.findAll()).hasSize(4);
        assertThat(batches.findAll()).hasSize(1);
    }

    @Test
    void 기간이_겹치는_파일은_새_거래만_들어간다() {
        upload(HEADER + JAN + FEB_TWICE);

        ImportResult result = upload(HEADER + FEB_TWICE + MAR);

        assertThat(result.saved()).isEqualTo(1);
        assertThat(result.duplicate()).isEqualTo(2);
        assertThat(transactions.findAll()).hasSize(4);
    }

    @Test
    void 숫자_표기가_달라도_같은_거래로_본다() {
        upload(HEADER + JAN);

        assertThat(upload(HEADER + "2025-01-02,BUY,JNJ,US,10.00,50.0,500.00,1.0,0,1300.00\n").saved()).isZero();
    }

    @Test
    void 같은_날의_금액이_다른_수수료_거래를_구분한다() {
        upload(HEADER + "2025-04-01,FEE,JNJ,US,0,,0,2,0,1400\n");

        assertThat(upload(HEADER + "2025-04-01,FEE,JNJ,US,0,,0,3,0,1400\n").saved()).isEqualTo(1);
    }

    @Test
    void 가져온_거래를_고친_뒤_같은_파일을_올려도_중복되지_않는다() {
        upload(HEADER + JAN);
        Transaction t = transactions.findAll().getFirst();
        transactions.update(new Transaction(t.id(), t.accountId(), t.tradeDate().plusDays(1), t.type(), t.symbol(),
                t.market(), t.currency(), new BigDecimal("20"), t.price(), new BigDecimal("1000"), t.fee(), t.tax(),
                t.fxRate(), t.source(), t.sourceKey(), t.memo()));

        assertThat(upload(HEADER + JAN).saved()).isZero();
        assertThat(transactions.findAll()).hasSize(1);
        assertThat(transactions.findAll().getFirst().quantity()).isEqualByComparingTo("20");
    }

    @Test
    void 미리보기는_저장하지_않고_두_번_확정해도_한_번만_저장한다() {
        ImportPreview preview = preview(HEADER + JAN);
        assertThat(transactions.findAll()).isEmpty();

        assertThat(imports.confirm(preview).saved()).isEqualTo(1);
        assertThat(imports.confirm(preview).saved()).isZero();
        assertThat(transactions.findAll()).hasSize(1);
    }

    @Test
    void 알_수_없는_행은_저장하지_않고_건수로_알린다() {
        ImportResult result = upload(HEADER + JAN + "2025-01-03,이체입금,JNJ,US,1,50,50,0,0,1300\n");

        assertThat(result.saved()).isEqualTo(1);
        assertThat(result.unknown()).isEqualTo(1);
    }

    @Test
    void 가져오기를_되돌리면_그_파일의_거래만_지우고_다시_올릴_수_있다() {
        upload(HEADER + JAN);
        long batchId = upload(HEADER + JAN + MAR).batchId().orElseThrow();

        assertThat(imports.undo(batchId)).isEqualTo(1);

        assertThat(transactions.findAll()).hasSize(1);
        assertThat(batches.findAll()).hasSize(1);
        assertThat(upload(HEADER + JAN + MAR).saved()).isEqualTo(1);
    }

    @Test
    void 가져온_거래로_보유_현황을_계산한다() {
        upload(HEADER + JAN + FEB_TWICE + MAR);
        MarketSnapshot market = new MarketSnapshot(
                Map.of(new InstrumentKey(Market.US, "JNJ"), new BigDecimal("55"),
                        new InstrumentKey(Market.KR, "005930"), new BigDecimal("80000")),
                Map.of("USD", new BigDecimal("1400")));

        List<Position> positions = new PortfolioCalculator()
                .calculate(accounts.findAll(), transactions.findAll(), market)
                .accounts().getFirst().positions();

        // 700,100 × 2, 501 × 1300
        assertThat(positions).extracting(position -> position.holding().costKrw().toString())
                .containsExactly("1400200 KRW", "651300 KRW");
    }

    private static final String NAMUH_HEADER = "거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래후예수금,"
            + "거래후잔고수량,이자금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,의뢰인성명,거래후외화예수금,실거래일자\n";
    // 최신 거래가 위. 입금 700,000 → 환전 667,000원으로 $500.45 → 달러 이용료 $0.31 (세금 60원은 예수금에서 빠지지 않는다)
    private static final String NAMUH = NAMUH_HEADER
            + "20240314,,,0,0,0.31,0.31,0,0,0,0,60,,외화예탁금이용료,,500.76,20240314\n"
            + "20240304,,,0,0,667000,500.45,33000,0,0,0,0,,외화매수,,500.45,20240304\n"
            + "20240304,,,0,0,700000,700000,700000,0,0,0,0,가짜,이체입금,가짜,0,20240304\n";

    @Autowired
    private FxRateRepository fxRates;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void 나무_파일의_예수금과_계산한_예수금을_비교한다() {
        fxRates.save(new FxRate("USD", LocalDate.of(2024, 3, 14), new BigDecimal("1310"), QuoteSource.MANUAL,
                Instant.now()));
        ImportPreview preview = namuh(NAMUH);

        assertThat(imports.balanceChecks(preview)).allMatch(BalanceCheck::matches)
                .extracting(check -> check.calculated().toString())
                .containsExactlyInAnyOrder("33000 KRW", "500.76 USD");
    }

    @Test
    void 달러_금액이_빠진_예전_이용료는_다시_가져오면_채운다() {
        fxRates.save(new FxRate("USD", LocalDate.of(2024, 3, 14), new BigDecimal("1310"), QuoteSource.MANUAL,
                Instant.now()));
        imports.confirm(namuh(NAMUH));
        jdbc.sql("UPDATE cash_flow SET usd = '0' WHERE type = 'INTEREST'").update();

        assertThat(imports.confirm(namuh(NAMUH)).repaired()).isEqualTo(1);
        assertThat(imports.confirm(namuh(NAMUH)).repaired()).isZero();
        assertThat(jdbc.sql("SELECT usd FROM cash_flow WHERE type = 'INTEREST'").query(String.class).single())
                .isEqualTo("0.31");
    }

    private ImportPreview namuh(String csv) {
        return imports.preview(accounts.getDefault().id(), "namuh.csv", csv.getBytes(StandardCharsets.UTF_8));
    }

    private ImportResult upload(String csv) {
        return imports.confirm(preview(csv));
    }

    private ImportPreview preview(String csv) {
        return imports.preview(accounts.getDefault().id(), "sample.csv", csv.getBytes(StandardCharsets.UTF_8));
    }
}
