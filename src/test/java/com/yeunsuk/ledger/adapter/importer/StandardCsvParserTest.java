package com.yeunsuk.ledger.adapter.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StandardCsvParserTest {

    private static final String HEADER =
            "tradeDate,type,symbol,market,currency,quantity,price,amount,fee,tax,fxRate,memo\n";

    private final StandardCsvParser parser = new StandardCsvParser((currency, date) ->
            date.equals(LocalDate.of(2025, 2, 3)) ? Optional.of(new BigDecimal("1450.5")) : Optional.empty());

    @Test
    void 모든_열을_거래로_바꾼다() {
        Transaction transaction = single(HEADER + "2025-01-02,BUY,JNJ,US,USD,10.5,50.10,526.05,1,0,1300.5,첫 매수");

        assertThat(transaction.accountId()).isEqualTo(1);
        assertThat(transaction.tradeDate()).hasToString("2025-01-02");
        assertThat(transaction.type()).isEqualTo(TransactionType.BUY);
        assertThat(transaction.quantity()).isEqualByComparingTo("10.5");
        assertThat(transaction.amount()).isEqualByComparingTo("526.05");
        assertThat(transaction.fxRate()).isEqualByComparingTo("1300.5");
        assertThat(transaction.source()).isEqualTo(TransactionSource.FILE);
        assertThat(transaction.memo()).isEqualTo("첫 매수");
    }

    @Test
    void 국내_종목코드의_앞자리_0을_되살린다() {
        assertThat(single(HEADER + "2025-01-02,BUY,5930,KR,,1,70000,70000,,,,").symbol()).isEqualTo("005930");
        assertThat(single(HEADER + "2025-01-02,BUY,005930,KR,,1,70000,70000,,,,").symbol()).isEqualTo("005930");
    }

    @Test
    void 천_단위_쉼표를_없애고_빈_수수료와_세금은_0으로_읽는다() {
        Transaction transaction = single(HEADER + "2025-01-02,BUY,005930,KR,,10,\"70,000\",\"700,000\",,,,");

        assertThat(transaction.amount()).isEqualByComparingTo("700000");
        assertThat(transaction.fee()).isEqualByComparingTo("0");
        assertThat(transaction.fxRate()).isEqualByComparingTo("1");
        assertThat(transaction.currency()).isEqualTo("KRW");
        assertThat(transaction.memo()).isNull();
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', value = {
            "2025-01-02,해외주식매수,JNJ,US,USD,1,50,50,0,0,1300,|알 수 없는 거래 유형: 해외주식매수",
            "2025-01-02,BUY,JNJ,JP,USD,1,50,50,0,0,1300,|알 수 없는 시장: JP",
            "2025/01/02,BUY,JNJ,US,USD,1,50,50,0,0,1300,|날짜는 yyyy-MM-dd 형식이어야 합니다: 2025/01/02",
            "2025-01-02,BUY,JNJ,US,USD,1,50,1E+05,0,0,1300,|총액(amount) 값이 숫자가 아닙니다: 1E+05",
            "2025-01-02,BUY,JNJ,US,USD,1,50,,0,0,1300,|총액(amount) 값이 없습니다",
            "2025-01-02,BUY,JNJ,US,USD,1,50,50,0,0,,|환율(fxRate) 값이 없고 환율 표에도 2025-01-02 환율이 없습니다",
            "2025-02-03,TRANSFER_IN,JNJ,US,USD,1,,50,0,0,,|입고는 원래 매수 당시의 평균 환율(fxRate)을 직접 적어야 합니다",
            "2025-01-02,BUY,JNJ,US,KRW,1,50,50,0,0,1300,|시장과 거래 통화가 맞지 않습니다",
            "2025-01-02,BUY,JNJ|열 개수가 머리글과 다릅니다"})
    void 해석하지_못한_행은_이유와_함께_알_수_없음으로_남긴다(String line, String problem) {
        List<ImportRow> rows = parse(HEADER + line + "\n2025-01-03,BUY,JNJ,US,USD,1,50,50,0,0,1300,");

        assertThat(rows).extracting(ImportRow::status).containsExactly(Status.UNKNOWN, Status.NEW);
        assertThat(rows.getFirst().problem()).isEqualTo(problem);
        assertThat(rows.getFirst().raw()).contains("JNJ");
    }

    @Test
    void 환율이_비어_있으면_환율_표의_거래일_값을_쓴다() {
        assertThat(single(HEADER + "2025-02-03,BUY,JNJ,US,,1,50,50,,,,").fxRate()).isEqualByComparingTo("1450.5");
        // 파일에 환율이 있으면 그 값이 먼저다
        assertThat(single(HEADER + "2025-02-03,BUY,JNJ,US,,1,50,50,,,1400,").fxRate()).isEqualByComparingTo("1400");
    }

    @Test
    void 필수_열이_없거나_모르는_열이_있으면_파일을_거부한다() {
        assertThatThrownBy(() -> parse("tradeDate,type\n2025-01-02,BUY"))
                .isInstanceOf(ImportFormatException.class).hasMessageContaining("amount, market, quantity, symbol");
        // fee를 잘못 쓴 열을 무시하면 수수료가 조용히 빠진다
        assertThatThrownBy(() -> parse("tradeDate,type,symbol,market,quantity,amount,fees\n"))
                .isInstanceOf(ImportFormatException.class).hasMessageContaining("fees");
        assertThatThrownBy(() -> parse("")).isInstanceOf(ImportFormatException.class);
        assertThatThrownBy(() -> parse(HEADER + "2025-01-02,\"닫지 않은 따옴표"))
                .isInstanceOf(ImportFormatException.class);
    }

    @Test
    void 엑셀이_저장한_BOM_UTF8과_CP949를_읽는다() {
        String csv = HEADER + "2025-01-02,BUY,JNJ,US,USD,1,50,50,0,0,1300,첫 매수";

        assertThat(parser.parse(1, CsvFile.read(("﻿" + csv).getBytes(StandardCharsets.UTF_8))).getFirst().transaction().memo())
                .isEqualTo("첫 매수");
        assertThat(parser.parse(1, CsvFile.read(csv.getBytes(Charset.forName("MS949")))).getFirst().transaction().memo())
                .isEqualTo("첫 매수");
    }

    private Transaction single(String csv) {
        List<ImportRow> rows = parse(csv);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().problem()).isNull();
        return rows.getFirst().transaction();
    }

    private List<ImportRow> parse(String csv) {
        return parser.parse(1, CsvFile.read(csv.getBytes(StandardCharsets.UTF_8)));
    }
}
