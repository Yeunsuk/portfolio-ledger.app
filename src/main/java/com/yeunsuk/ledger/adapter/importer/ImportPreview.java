package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.input.MissingInfo;
import java.util.List;

/**
 * 확정하기 전의 가져오기 결과. 아직 아무것도 저장하지 않았다.
 *
 * @param statedBalances 파일에 적힌 마지막 예수금. 예수금 열이 없는 파일은 빈 목록
 */
public record ImportPreview(long accountId, String fileName, String mappingProfile, List<ImportRow> rows,
        List<StatedBalance> statedBalances) {

    public ImportPreview {
        rows = List.copyOf(rows);
        statedBalances = List.copyOf(statedBalances);
    }

    /** 모자란 정보. 여러 행이 같은 정보를 필요로 하면 한 번만 나온다. */
    public List<MissingInfo> missing() {
        return rows.stream().flatMap(row -> row.missing().stream()).distinct().toList();
    }

    public long count(ImportRow.Status status) {
        return rows.stream().filter(row -> row.status() == status).count();
    }
}
