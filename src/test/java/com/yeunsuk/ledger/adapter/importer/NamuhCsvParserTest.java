package com.yeunsuk.ledger.adapter.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.adapter.input.MissingInfo;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionType;
import com.yeunsuk.ledger.core.port.IsinSymbolRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 실제 내보내기 파일과 열 구성만 같고 종목, 금액, 이름은 모두 지어낸 값이다. */
class NamuhCsvParserTest {

    private static final String HEADER = "거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래후예수금,"
            + "거래후잔고수량,이자금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,의뢰인성명,거래후외화예수금,실거래일자\n";
    private static final String ISIN = "US0000000010";
    private static final String DIVIDEND = "20240314,가짜 배당 ETF,US0000000010,0,0,4.25,4.25,0,0,0,0,0,,외화배당금입금,,9,20240314\n";
    private static final String BUY = "20240305,가짜 배당 ETF,US0000000010,10,50,500,500.45,0,10,0,0,0,,외화증권매수,,5,20240305\n";
    private static final String EXCHANGE = "20240304,,,0,0,667000,500.45,100,0,0,0,0,,외화매수,,505,20240304\n";
    private static final String DEPOSIT = "20240304,,,0,0,700000,700000,700000,0,0,0,0,홍길동,이체입금,홍길동,0,20240304\n";

    private final Map<String, String> tickers = new HashMap<>(Map.of(ISIN, "FAKE"));
    private final Map<LocalDate, BigDecimal> rates =
            new HashMap<>(Map.of(LocalDate.of(2024, 3, 14), new BigDecimal("1310")));
    private final NamuhCsvParser parser = new NamuhCsvParser(
            (currency, date) -> Optional.ofNullable(rates.get(date)), new IsinSymbolRepository() {
                @Override
                public Optional<String> findSymbol(String isin) {
                    return Optional.ofNullable(tickers.get(isin));
                }

                @Override
                public void save(String isin, String symbol) {
                    tickers.put(isin, symbol);
                }
            }, new InstrumentMaster(""));

    @Test
    void 오래된_거래부터_읽고_입금과_환전은_현금_흐름으로_읽는다() {
        List<ImportRow> rows = parse(DIVIDEND + BUY + EXCHANGE + DEPOSIT);

        assertThat(rows).extracting(ImportRow::status)
                .containsOnly(Status.NEW);
        assertThat(rows.get(0).cashFlow().type()).isEqualTo(CashFlowType.DEPOSIT);
        assertThat(rows.get(1).cashFlow()).satisfies(exchange -> {
            assertThat(exchange.type()).isEqualTo(CashFlowType.EXCHANGE);
            assertThat(exchange.amountKrw()).isEqualByComparingTo("667000");
            assertThat(exchange.usd()).isEqualByComparingTo("500.45");
        });
        assertThat(rows).extracting(ImportRow::number).containsExactly(4L, 3L, 2L, 1L);
        // 오래된 순으로 다시 저장한 파일은 뒤집지 않는다
        assertThat(parse(DEPOSIT + EXCHANGE + BUY + DIVIDEND)).extracting(ImportRow::number)
                .containsExactly(1L, 2L, 3L, 4L);
    }

    @Test
    void 해외_매수는_정산금액에서_수수료를_구하고_직전_환전_환율을_쓴다() {
        Transaction buy = parse(BUY + EXCHANGE).getLast().transaction();

        assertThat(buy.type()).isEqualTo(TransactionType.BUY);
        assertThat(buy.symbol()).isEqualTo("FAKE");
        assertThat(buy.market()).isEqualTo(Market.US);
        assertThat(buy.amount()).isEqualByComparingTo("500");
        assertThat(buy.fee()).isEqualByComparingTo("0.45");
        assertThat(buy.fxRate()).isEqualByComparingTo("1332.80"); // 667,000 ÷ 500.45
        assertThat(buy.memo()).isEqualTo("2024-03-04 환전 환율");
    }

    @Test
    void 환전이_너무_오래되었으면_쓰지_않고_환율을_묻는다() {
        ImportRow row = parse(BUY + EXCHANGE.replace("20240304", "20240226")).getLast();

        assertThat(row.status()).isEqualTo(Status.UNKNOWN);
        assertThat(row.missing()).containsExactly(new MissingInfo.FxRate(LocalDate.of(2024, 3, 5)));
    }

    @Test
    void 해외_배당은_환전_환율이_아니라_입금일_환율을_쓴다() {
        Transaction dividend = parse(DIVIDEND + BUY + EXCHANGE).getLast().transaction();

        assertThat(dividend.type()).isEqualTo(TransactionType.DIVIDEND);
        assertThat(dividend.netProceeds().amount()).isEqualByComparingTo("4.25");
        assertThat(dividend.fxRate()).isEqualByComparingTo("1310");
        assertThat(dividend.memo()).isNull();
    }

    @Test
    void 국내_배당은_거래금액과_정산금액의_차이를_세금으로_본다() {
        Transaction dividend = parse(
                "20240520,가짜전자,000010,0,0,10000,8460,0,0,0,0,1540,,배당금,,0,20240520\n").getFirst().transaction();

        assertThat(dividend.symbol()).isEqualTo("000010");
        assertThat(dividend.market()).isEqualTo(Market.KR);
        assertThat(dividend.amount()).isEqualByComparingTo("10000");
        assertThat(dividend.tax()).isEqualByComparingTo("1540");
    }

    @Test
    void 국내_매수는_수수료를_넣고_환율은_1이다() {
        Transaction buy = parse("20240305,가짜전자,000010,3,1000,3000,3010,0,3,0,10,0,,코스피매수,,0,20240305\n" + EXCHANGE)
                .getLast().transaction();

        assertThat(buy.type()).isEqualTo(TransactionType.BUY);
        assertThat(buy.market()).isEqualTo(Market.KR);
        assertThat(buy.grossCost().amount()).isEqualByComparingTo("3010");
        assertThat(buy.fxRate()).isEqualByComparingTo("1");
        assertThat(buy.memo()).isNull(); // 환전 환율은 해외 매수에만 쓴다
    }

    @Test
    void 예탁금이용료는_세금을_뺀_수익으로_읽는다() {
        CashFlow interest = parse("20240415,,,0,0,300,260,0,0,0,0,40,,예탁금이용료,,0,20240414\n")
                .getFirst().cashFlow();

        assertThat(interest.type()).isEqualTo(CashFlowType.INTEREST);
        assertThat(interest.netKrw().amount()).isEqualByComparingTo("260");
    }

    @Test
    void 모르는_티커와_환율을_한꺼번에_알려준다() {
        tickers.clear();
        rates.clear();

        assertThat(parse(DIVIDEND).getFirst().missing()).containsExactly(
                new MissingInfo.Ticker(ISIN, "가짜 배당 ETF"), new MissingInfo.FxRate(LocalDate.of(2024, 3, 14)));
    }

    @Test
    void 티커를_고쳐도_중복_방지_키는_그대로다() {
        String before = parse(DIVIDEND).getFirst().transaction().sourceKey();
        tickers.put(ISIN, "REAL");

        Transaction after = parse(DIVIDEND).getFirst().transaction();

        assertThat(after.symbol()).isEqualTo("REAL");
        assertThat(after.sourceKey()).isEqualTo(before);
    }

    @Test
    void 확인하지_못한_거래_종류와_맞지_않는_금액은_저장하지_않는다() {
        assertThat(only(BUY.replace("외화증권매수", "처음 보는 거래"))).contains("알 수 없는 거래 유형: 처음 보는 거래");
        assertThat(only(BUY.replace("500.45", "499"))).contains("차이가 수수료·세금과 맞지 않습니다");
        assertThat(only(BUY.replace("0,10,0,0,0,", "0,10,0,0.30,0,"))).contains("차이가 수수료·세금과 맞지 않습니다");
        assertThat(only(BUY.replace(",20240305\n", ",20240303\n"))).contains("실거래일자가 다릅니다");
        assertThat(only(BUY.replace(ISIN, "JP0000000010"))).contains("ISIN이 아닙니다");
    }

    /** 월 배당을 주식으로 주는 종목: 주식배당 기록, 세금 출금, 이틀 뒤 단수주 매각대금, 가끔 세금 환급 */
    private static final String STOCK_DIVIDEND = "20240320,가짜 배당 ETF,US0000000010,0,0,0,0,0,0,0,0,0,,외화배당주,,0,20240320\n";
    private static final String TAX_OUT = "20240320,가짜 배당 ETF,US0000000010,0,0,0.04,0.04,0,0,0,0,0,,외화세금출금,,8.96,20240320\n";
    private static final String FRACTION = "20240322,가짜 배당 ETF,US0000000010,0,0,0.26,0.26,0,0,0,0,0,,외화단수주매각대금,,9.22,20240322\n";
    private static final String REFUND = "20240325,가짜 배당 ETF,US0000000010,0,0,0.01,0.01,0,0,0,0,0,,외화제세금환급,,9.23,20240325\n";
    /** 달러 이용료는 달러로, 세금은 원화로 적혀 있다 */
    private static final String USD_INTEREST = "20240314,,,0,0,0.31,0.31,0,0,0,0,60,,외화예탁금이용료,,9.54,20240314\n";

    @Test
    void 주식배당은_건너뛰고_단수주_매각대금은_배당_세금은_세금_조정으로_읽는다() {
        rates.put(LocalDate.of(2024, 3, 20), new BigDecimal("1320"));
        rates.put(LocalDate.of(2024, 3, 22), new BigDecimal("1322"));
        rates.put(LocalDate.of(2024, 3, 25), new BigDecimal("1325"));

        List<ImportRow> rows = parse(REFUND + FRACTION + TAX_OUT + STOCK_DIVIDEND);

        assertThat(rows).extracting(ImportRow::status)
                .containsExactly(Status.SKIPPED, Status.NEW, Status.NEW, Status.NEW);
        assertThat(rows.get(0).problem()).contains("주식배당");
        assertThat(rows.get(1).transaction()).satisfies(tax -> {
            assertThat(tax.type()).isEqualTo(TransactionType.TAX_ADJUST);
            assertThat(tax.symbol()).isEqualTo("FAKE");
            assertThat(tax.amount()).isEqualByComparingTo("0");
            assertThat(tax.tax()).isEqualByComparingTo("0.04");
            assertThat(tax.fxRate()).isEqualByComparingTo("1320");
        });
        assertThat(rows.get(2).transaction()).satisfies(fraction -> {
            assertThat(fraction.type()).isEqualTo(TransactionType.DIVIDEND);
            assertThat(fraction.amount()).isEqualByComparingTo("0.26");
            assertThat(fraction.tax()).isEqualByComparingTo("0");
            assertThat(fraction.memo()).isEqualTo("단수주 매각대금");
        });
        assertThat(rows.get(3).transaction()).satisfies(refund -> {
            assertThat(refund.type()).isEqualTo(TransactionType.TAX_ADJUST);
            assertThat(refund.tax()).isEqualByComparingTo("-0.01");
        });
    }

    @Test
    void 수량이나_금액이_있는_주식배당은_알_수_없음이다() {
        assertThat(only(STOCK_DIVIDEND.replace("US0000000010,0,0,0,", "US0000000010,3,0,0,")))
                .contains("아직 읽지 못합니다");
    }

    @Test
    void 달러_이용료는_입금일_환율로_원화로_바꾸고_세금은_원화_그대로_쓴다() {
        CashFlow interest = parse(USD_INTEREST).getFirst().cashFlow();

        assertThat(interest.type()).isEqualTo(CashFlowType.INTEREST);
        assertThat(interest.amountKrw()).isEqualByComparingTo("406"); // 0.31 × 1,310
        assertThat(interest.taxKrw()).isEqualByComparingTo("60");
        assertThat(interest.usd()).isEqualByComparingTo("0.31"); // 예수금은 달러로 는다
    }

    @Test
    void 통화마다_그_통화가_움직인_마지막_행의_예수금을_읽는다() {
        // 달러가 움직인 행의 원화 예수금 칸은 0이므로 쓰지 않는다
        List<StatedBalance> balances = NamuhCsvParser.statedBalances(
                CsvFile.read((HEADER + DIVIDEND + BUY + EXCHANGE + DEPOSIT).getBytes(StandardCharsets.UTF_8)));

        assertThat(balances).containsExactlyInAnyOrder(
                new StatedBalance(LocalDate.of(2024, 3, 4), "KRW", new BigDecimal("100")),
                new StatedBalance(LocalDate.of(2024, 3, 14), "USD", new BigDecimal("9")));
    }

    @Test
    void 달러_이용료의_중복_방지_키는_환율이_바뀌어도_그대로다() {
        String before = parse(USD_INTEREST).getFirst().sourceKey();
        rates.put(LocalDate.of(2024, 3, 14), new BigDecimal("1400"));

        ImportRow after = parse(USD_INTEREST).getFirst();

        assertThat(after.cashFlow().amountKrw()).isEqualByComparingTo("434");
        assertThat(after.sourceKey()).isEqualTo(before);
    }

    @Test
    void 달러_이용료_환율이_없으면_채워_달라고_한다() {
        rates.clear();
        ImportRow row = parse(USD_INTEREST).getFirst();

        assertThat(row.status()).isEqualTo(Status.UNKNOWN);
        assertThat(row.missing()).containsExactly(new MissingInfo.FxRate(LocalDate.of(2024, 3, 14)));
    }

    @Test
    void 모르는_ISIN은_종목마스터_파일에서_티커를_찾고_사용자가_적은_티커가_먼저다(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("m_gtsstock.mst");
        Files.write(file, InstrumentMasterTest.file(
                InstrumentMasterTest.record("USA", "MASTER", ISIN, "가짜 배당 ETF"),
                InstrumentMasterTest.record("USA", "OTHER", "US0000000028", "다른 가짜")));
        NamuhCsvParser withMaster = new NamuhCsvParser((currency, date) -> Optional.ofNullable(rates.get(date)),
                new IsinSymbolRepository() {
                    @Override
                    public Optional<String> findSymbol(String isin) {
                        return Optional.ofNullable(tickers.get(isin));
                    }

                    @Override
                    public void save(String isin, String symbol) {
                        tickers.put(isin, symbol);
                    }
                }, new InstrumentMaster(file.toString()));
        String other = DIVIDEND.replace(ISIN, "US0000000028");

        List<ImportRow> rows = withMaster.parse(1, CsvFile.read((HEADER + other + DIVIDEND).getBytes(StandardCharsets.UTF_8)));

        assertThat(rows).extracting(ImportRow::status).containsOnly(Status.NEW);
        assertThat(rows).extracting(row -> row.transaction().symbol()).containsExactly("FAKE", "OTHER");
    }

    @Test
    void 미리보기에_사람_이름을_담지_않는다() {
        assertThat(parse(DEPOSIT.replace("이체입금", "처음 보는 입금") + DEPOSIT))
                .allSatisfy(row -> assertThat(row.toString()).doesNotContain("홍길동"));
    }

    @Test
    void 필요한_열이_없으면_파일을_거부한다() {
        assertThatThrownBy(() -> parser.parse(1, CsvFile.read("거래일자,적요코드한글약명\n".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(ImportFormatException.class).hasMessageContaining("정산금액");
    }

    private String only(String line) {
        rates.put(LocalDate.of(2024, 3, 5), new BigDecimal("1330"));
        ImportRow row = parse(line).getFirst();
        assertThat(row.status()).isEqualTo(Status.UNKNOWN);
        return row.problem();
    }

    private List<ImportRow> parse(String lines) {
        return parser.parse(1, CsvFile.read((HEADER + lines).getBytes(StandardCharsets.UTF_8)));
    }
}
