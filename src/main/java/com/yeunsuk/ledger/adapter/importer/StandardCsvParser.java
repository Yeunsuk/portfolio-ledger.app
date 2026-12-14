package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.input.TransactionText;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.port.FxRateLookup;
import java.util.List;
import java.util.Set;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

/** 표준 CSV 형식을 읽는다 (DESIGN.md 7장). 열 이름은 Transaction 필드 이름과 같다. */
@Component
class StandardCsvParser {

    static final String PROFILE = "standard";

    private static final Set<String> REQUIRED = Set.of("tradeDate", "type", "symbol", "market", "quantity", "amount");
    private static final Set<String> OPTIONAL = Set.of("currency", "price", "fee", "tax", "fxRate", "memo");

    private final FxRateLookup fxRates;

    StandardCsvParser(FxRateLookup fxRates) {
        this.fxRates = fxRates;
    }

    List<ImportRow> parse(long accountId, CsvFile file) {
        requireKnownColumns(file);
        SourceKeyGenerator sourceKeys = new SourceKeyGenerator();
        return file.records().stream().map(record -> parseRow(accountId, record, sourceKeys)).toList();
    }

    private ImportRow parseRow(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
        List<String> raw = record.toList();
        try {
            if (!record.isConsistent()) {
                throw new IllegalArgumentException("열 개수가 머리글과 다릅니다");
            }
            return ImportRow.parsed(record.getRecordNumber(), toTransaction(accountId, record, sourceKeys), raw);
        } catch (IllegalArgumentException e) {
            return ImportRow.unknown(record.getRecordNumber(), e, raw);
        }
    }

    private Transaction toTransaction(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
        TransactionText text = new TransactionText(value(record, "tradeDate"), value(record, "type"),
                value(record, "symbol"), value(record, "market"), value(record, "currency"),
                value(record, "quantity"), value(record, "price"), value(record, "amount"), value(record, "fee"),
                value(record, "tax"), value(record, "fxRate"), value(record, "memo"));
        Transaction transaction = text.toTransaction(0, accountId, TransactionSource.FILE, "", fxRates);
        return transaction.withSourceKey(sourceKeys.next(transaction, transaction.symbol()));
    }

    private static String value(CSVRecord record, String column) {
        return record.isMapped(column) ? record.get(column) : "";
    }

    /** 열 이름을 잘못 쓰면 수수료 같은 값이 조용히 빠지므로 모르는 열도 거부한다. */
    private static void requireKnownColumns(CsvFile file) {
        file.requireColumns(REQUIRED);
        List<String> unknown = file.header().stream()
                .filter(column -> !REQUIRED.contains(column) && !OPTIONAL.contains(column))
                .toList();
        if (!unknown.isEmpty()) {
            throw new ImportFormatException("알 수 없는 열이 있습니다: " + String.join(", ", unknown));
        }
    }
}
