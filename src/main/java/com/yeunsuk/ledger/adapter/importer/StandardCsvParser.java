package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.input.TransactionText;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.port.FxRateLookup;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

/** 표준 CSV 형식을 읽는다 (DESIGN.md 7장). 열 이름은 Transaction 필드 이름과 같다. */
@Component
class StandardCsvParser {

    static final String PROFILE = "standard";

    private static final Set<String> REQUIRED = Set.of("tradeDate", "type", "symbol", "market", "quantity", "amount");
    private static final Set<String> OPTIONAL = Set.of("currency", "price", "fee", "tax", "fxRate", "memo");

    private static final CSVFormat FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setTrim(true)
            .get();

    private final FxRateLookup fxRates;

    StandardCsvParser(FxRateLookup fxRates) {
        this.fxRates = fxRates;
    }

    List<ImportRow> parse(long accountId, byte[] content) {
        try (CSVParser parser = CSVParser.parse(new StringReader(decode(content)), FORMAT)) {
            requireKnownColumns(parser.getHeaderNames());
            SourceKeyGenerator sourceKeys = new SourceKeyGenerator();
            List<ImportRow> rows = new ArrayList<>();
            for (CSVRecord record : parser) {
                rows.add(parseRow(accountId, record, sourceKeys));
            }
            return rows;
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            throw new ImportFormatException("CSV 파일을 읽을 수 없습니다: " + e.getMessage(), e);
        }
    }

    private ImportRow parseRow(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
        List<String> raw = record.toList();
        try {
            if (!record.isConsistent()) {
                throw new IllegalArgumentException("열 개수가 머리글과 다릅니다");
            }
            return ImportRow.parsed(record.getRecordNumber(), toTransaction(accountId, record, sourceKeys), raw);
        } catch (IllegalArgumentException e) {
            return ImportRow.unknown(record.getRecordNumber(), e.getMessage(), raw);
        }
    }

    private Transaction toTransaction(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
        TransactionText text = new TransactionText(value(record, "tradeDate"), value(record, "type"),
                value(record, "symbol"), value(record, "market"), value(record, "currency"),
                value(record, "quantity"), value(record, "price"), value(record, "amount"), value(record, "fee"),
                value(record, "tax"), value(record, "fxRate"), value(record, "memo"));
        Transaction transaction = text.toTransaction(0, accountId, TransactionSource.FILE, "", fxRates);
        return transaction.withSourceKey(sourceKeys.next(transaction));
    }

    private static String value(CSVRecord record, String column) {
        return record.isMapped(column) ? record.get(column) : "";
    }

    /** 열 이름을 잘못 쓰면 수수료 같은 값이 조용히 빠지므로 모르는 열도 거부한다. */
    private static void requireKnownColumns(List<String> header) {
        List<String> missing = REQUIRED.stream().filter(column -> !header.contains(column)).sorted().toList();
        if (!missing.isEmpty()) {
            throw new ImportFormatException("필수 열이 없습니다: " + String.join(", ", missing));
        }
        List<String> unknown = header.stream()
                .filter(column -> !REQUIRED.contains(column) && !OPTIONAL.contains(column))
                .toList();
        if (!unknown.isEmpty()) {
            throw new ImportFormatException("알 수 없는 열이 있습니다: " + String.join(", ", unknown));
        }
    }

    /** UTF-8이 아니면 한국어 엑셀이 저장하는 CP949로 읽는다. */
    private static String decode(byte[] content) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            text = new String(content, Charset.forName("MS949"));
        }
        return text.startsWith("﻿") ? text.substring(1) : text;
    }
}
