package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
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

    // 1E+05 같은 지수 표기는 엑셀이 자릿수를 잃은 값일 수 있어 받지 않는다
    private static final Pattern NUMBER = Pattern.compile("-?(\\d+|\\d{1,3}(,\\d{3})+)(\\.\\d+)?");
    private static final Pattern SHORT_KR_CODE = Pattern.compile("\\d{1,5}");

    private static final CSVFormat FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setTrim(true)
            .get();

    List<ImportRow> parse(long accountId, byte[] content) {
        try (CSVParser parser = CSVParser.parse(new StringReader(decode(content)), FORMAT)) {
            requireKnownColumns(parser.getHeaderNames());
            SourceKeyGenerator sourceKeys = new SourceKeyGenerator(accountId);
            List<ImportRow> rows = new ArrayList<>();
            for (CSVRecord record : parser) {
                rows.add(parseRow(accountId, record, sourceKeys));
            }
            return rows;
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            throw new ImportFormatException("CSV 파일을 읽을 수 없습니다: " + e.getMessage(), e);
        }
    }

    private static ImportRow parseRow(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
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

    private static Transaction toTransaction(long accountId, CSVRecord record, SourceKeyGenerator sourceKeys) {
        LocalDate tradeDate = date(required(record, "tradeDate"));
        TransactionType type = constant(TransactionType.class, "거래 유형", required(record, "type"));
        Market market = constant(Market.class, "시장", required(record, "market"));
        String symbol = symbol(market, required(record, "symbol"));
        String currency = optional(record, "currency", market.currency()).toUpperCase(Locale.ROOT);
        BigDecimal quantity = number("quantity", required(record, "quantity"));
        BigDecimal amount = number("amount", required(record, "amount"));
        BigDecimal price = number("price", type == TransactionType.BUY || type == TransactionType.SELL
                ? required(record, "price") : optional(record, "price", "0"));
        BigDecimal fee = number("fee", optional(record, "fee", "0"));
        BigDecimal tax = number("tax", optional(record, "tax", "0"));
        BigDecimal fxRate = number("fxRate", market.currency().equals(Money.KRW)
                ? optional(record, "fxRate", "1") : required(record, "fxRate"));

        return new Transaction(0, accountId, tradeDate, type, symbol, market, currency, quantity, price, amount, fee,
                tax, fxRate, TransactionSource.FILE,
                sourceKeys.next(tradeDate, type, symbol, quantity, amount, fee, tax),
                optional(record, "memo", null));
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

    private static String required(CSVRecord record, String column) {
        String value = optional(record, column, null);
        if (value == null) {
            throw new IllegalArgumentException(column + " 값이 없습니다");
        }
        return value;
    }

    private static String optional(CSVRecord record, String column, String defaultValue) {
        String value = record.isMapped(column) ? record.get(column) : "";
        return value.isBlank() ? defaultValue : value;
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("날짜는 yyyy-MM-dd 형식이어야 합니다: " + value, e);
        }
    }

    private static BigDecimal number(String column, String value) {
        if (!NUMBER.matcher(value).matches()) {
            throw new IllegalArgumentException(column + " 값이 숫자가 아닙니다: " + value);
        }
        return new BigDecimal(value.replace(",", ""));
    }

    /** 엑셀이 숫자로 바꾼 국내 종목코드의 앞자리 0을 되살린다. */
    private static String symbol(Market market, String value) {
        if (market == Market.KR && SHORT_KR_CODE.matcher(value).matches()) {
            return "0".repeat(6 - value.length()) + value;
        }
        return value.toUpperCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String label, String value) {
        return Arrays.stream(type.getEnumConstants())
                .filter(constant -> constant.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 " + label + ": " + value));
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
