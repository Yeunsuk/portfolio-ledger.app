package com.yeunsuk.ledger.adapter.importer;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/** 글자로만 읽은 CSV. 숫자로 바꾸지 않으므로 종목 코드의 앞자리 0이 남는다. */
record CsvFile(List<String> header, List<CSVRecord> records) {

    private static final CSVFormat FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setTrim(true)
            .get();

    static CsvFile read(byte[] content) {
        try (CSVParser parser = CSVParser.parse(new StringReader(decode(content)), FORMAT)) {
            return new CsvFile(parser.getHeaderNames(), parser.getRecords());
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            throw new ImportFormatException("CSV 파일을 읽을 수 없습니다: " + e.getMessage(), e);
        }
    }

    void requireColumns(Collection<String> required) {
        List<String> missing = required.stream().filter(column -> !header.contains(column)).sorted().toList();
        if (!missing.isEmpty()) {
            throw new ImportFormatException("필수 열이 없습니다: " + String.join(", ", missing));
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
