package com.yeunsuk.ledger.adapter.importer;

import java.util.List;

/** 확정하기 전의 가져오기 결과. 아직 아무것도 저장하지 않았다. */
public record ImportPreview(long accountId, String fileName, String mappingProfile, List<ImportRow> rows) {

    public ImportPreview {
        rows = List.copyOf(rows);
    }

    public long count(ImportRow.Status status) {
        return rows.stream().filter(row -> row.status() == status).count();
    }
}
