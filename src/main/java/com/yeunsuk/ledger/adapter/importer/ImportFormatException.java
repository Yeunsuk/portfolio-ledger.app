package com.yeunsuk.ledger.adapter.importer;

/** 파일 전체를 읽을 수 없을 때. 행 하나의 문제는 {@link ImportRow}로 보여준다. */
public class ImportFormatException extends RuntimeException {

    public ImportFormatException(String message) {
        super(message);
    }

    public ImportFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
