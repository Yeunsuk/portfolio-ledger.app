package com.yeunsuk.ledger.core.model;

import java.time.Instant;
import java.util.Objects;

/** 파일 가져오기 한 번의 기록. 가져오기를 되돌릴 때 기준이 된다. */
public record ImportBatch(long id, String fileName, Instant importedAt, int transactionCount, String mappingProfile) {

    public ImportBatch {
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(importedAt, "importedAt");
        Objects.requireNonNull(mappingProfile, "mappingProfile");
    }
}
