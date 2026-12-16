package com.yeunsuk.ledger.adapter.importer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * NH투자증권 해외주식 종목마스터 파일(m_gtsstock.mst)에서 미국 종목의 ISIN으로 티커를 찾는다 (설계서 7.2).
 * 파일은 사용자가 서버에 직접 두고 경로를 ledger.instrument-master.path로 알려 준다.
 * 경로가 비었거나 파일이 없으면 찾지 않고, 지금처럼 미리보기에서 티커를 묻는다.
 * 파일을 바꿔 넣으면 다음 조회 때 다시 읽는다.
 */
@Component
class InstrumentMaster {

    private static final Logger log = LoggerFactory.getLogger(InstrumentMaster.class);

    static final int RECORD_LENGTH = 164;
    private static final Charset CP949 = Charset.forName("MS949");
    private static final int NATION_OFFSET = 95;
    private static final int NATION_LENGTH = 3;
    private static final int SYMBOL_OFFSET = 98;
    private static final int SYMBOL_LENGTH = 12;
    private static final int ISIN_OFFSET = 113;
    private static final int ISIN_LENGTH = 12;
    private static final String USA = "USA";

    private final Path path;
    private Map<String, String> symbols = Map.of();
    /** 마지막으로 읽은(또는 읽지 못한) 파일의 수정 시각. 같으면 다시 읽지 않는다 */
    private FileTime loadedAt;
    private boolean missingLogged;

    InstrumentMaster(@Value("${ledger.instrument-master.path:}") String path) {
        this.path = path == null || path.isBlank() ? null : toPath(path.strip());
    }

    /** 경로를 잘못 적어도 앱은 뜨고, 티커는 지금처럼 묻는다. */
    private static Path toPath(String value) {
        try {
            return Path.of(value);
        } catch (InvalidPathException e) {
            log.warn("종목마스터 파일 경로가 올바르지 않아 해외 티커를 자동으로 찾지 않습니다: {}. "
                    + ".env에서는 따옴표 없이 / 로 적습니다 (예: C:/Users/me/m_gtsstock.mst)", value);
            return null;
        }
    }

    /** @return 마스터 파일에 있는 미국 종목의 티커 */
    synchronized Optional<String> symbolOf(String isin) {
        if (path == null) {
            return Optional.empty();
        }
        reloadIfChanged();
        return Optional.ofNullable(symbols.get(isin));
    }

    private void reloadIfChanged() {
        FileTime modified;
        try {
            modified = Files.getLastModifiedTime(path);
        } catch (IOException e) {
            if (!missingLogged) {
                log.warn("종목마스터 파일이 없어 해외 티커를 자동으로 찾지 않습니다: {}", path);
                missingLogged = true;
            }
            symbols = Map.of();
            loadedAt = null;
            return;
        }
        missingLogged = false;
        if (modified.equals(loadedAt)) {
            return;
        }
        loadedAt = modified;
        try {
            symbols = parse(Files.readAllBytes(path));
            log.info("종목마스터 파일을 읽었습니다: 미국 종목 {}개", symbols.size());
        } catch (IOException | IllegalArgumentException e) {
            log.warn("종목마스터 파일을 읽지 못해 해외 티커를 자동으로 찾지 않습니다: {}", e.getMessage());
            symbols = Map.of();
        }
    }

    /** 고정 164바이트 레코드, 머리글 없음, 레코드 끝은 LF. 미국(국가코드 USA) 종목만 남긴다. */
    static Map<String, String> parse(byte[] content) {
        if (content.length == 0 || content.length % RECORD_LENGTH != 0) {
            throw new IllegalArgumentException("레코드 길이(" + RECORD_LENGTH + "바이트)가 맞지 않습니다");
        }
        Map<String, String> found = new HashMap<>();
        for (int start = 0; start < content.length; start += RECORD_LENGTH) {
            if (content[start + RECORD_LENGTH - 1] != '\n') {
                throw new IllegalArgumentException("레코드가 줄바꿈으로 끝나지 않습니다");
            }
            if (!USA.equals(field(content, start + NATION_OFFSET, NATION_LENGTH))) {
                continue;
            }
            String isin = field(content, start + ISIN_OFFSET, ISIN_LENGTH);
            String symbol = field(content, start + SYMBOL_OFFSET, SYMBOL_LENGTH);
            if (!isin.isEmpty() && !symbol.isEmpty()) {
                found.putIfAbsent(isin, symbol);
            }
        }
        return Map.copyOf(found);
    }

    private static String field(byte[] content, int offset, int length) {
        return new String(content, offset, length, CP949).strip();
    }
}
