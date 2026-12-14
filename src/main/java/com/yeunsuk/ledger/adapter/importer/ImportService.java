package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.core.model.ImportBatch;
import com.yeunsuk.ledger.core.port.CashFlowRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 파일 가져오기: 미리보기, 확정, 되돌리기. */
@Service
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);

    private final StandardCsvParser standard;
    private final NamuhCsvParser namuh;
    private final TransactionRepository transactions;
    private final CashFlowRepository cashFlows;
    private final ImportBatchRepository batches;

    ImportService(StandardCsvParser standard, NamuhCsvParser namuh, TransactionRepository transactions,
            CashFlowRepository cashFlows, ImportBatchRepository batches) {
        this.standard = standard;
        this.namuh = namuh;
        this.transactions = transactions;
        this.cashFlows = cashFlows;
        this.batches = batches;
    }

    /**
     * 저장하지 않고 행마다 상태를 구분한다. 파일 형식은 머리글을 보고 정한다.
     *
     * @throws ImportFormatException 파일 전체를 읽을 수 없을 때
     */
    public ImportPreview preview(long accountId, String fileName, byte[] content) {
        Set<String> existing = savedKeys(accountId);
        CsvFile file = CsvFile.read(content);
        boolean fromNamuh = NamuhCsvParser.accepts(file);
        List<ImportRow> parsed = fromNamuh ? namuh.parse(accountId, file) : standard.parse(accountId, file);
        List<ImportRow> rows = parsed.stream()
                .map(row -> row.status() == Status.NEW && existing.contains(row.sourceKey())
                        ? row.asDuplicate() : row)
                .toList();
        return new ImportPreview(accountId, fileName, fromNamuh ? NamuhCsvParser.PROFILE : StandardCsvParser.PROFILE, rows);
    }

    /** 신규 거래만 저장한다. 미리보기 뒤에 들어온 거래와 겹치지 않도록 중복을 다시 확인한다. */
    @Transactional
    public ImportResult confirm(ImportPreview preview) {
        Set<String> existing = savedKeys(preview.accountId());
        List<ImportRow> fresh = preview.rows().stream()
                .filter(row -> row.status() == Status.NEW)
                .filter(row -> !existing.contains(row.sourceKey()))
                .toList();
        int unknown = (int) preview.count(Status.UNKNOWN);
        int duplicate = preview.rows().size() - unknown - fresh.size();
        if (fresh.isEmpty()) {
            return new ImportResult(Optional.empty(), 0, duplicate, unknown);
        }

        long batchId = batches.insert(
                new ImportBatch(0, preview.fileName(), Instant.now(), fresh.size(), preview.mappingProfile()));
        for (ImportRow row : fresh) {
            if (row.cashFlow() != null) {
                cashFlows.insert(row.cashFlow(), batchId);
            } else {
                transactions.insertIfAbsent(row.transaction(), batchId)
                        .orElseThrow(() -> new IllegalStateException("저장 중에 같은 거래가 추가되었습니다"));
            }
        }
        log.info("가져오기 확정: batchId={}, 저장={}, 중복={}, 알 수 없음={}", batchId, fresh.size(), duplicate, unknown);
        return new ImportResult(Optional.of(batchId), fresh.size(), duplicate, unknown);
    }

    /** @return 삭제한 거래와 현금 흐름 수 */
    @Transactional
    public int undo(long batchId) {
        int deleted = transactions.deleteByImportBatch(batchId) + cashFlows.deleteByImportBatch(batchId);
        batches.delete(batchId);
        log.info("가져오기 되돌리기: batchId={}, 삭제={}", batchId, deleted);
        return deleted;
    }

    private Set<String> savedKeys(long accountId) {
        Set<String> keys = new HashSet<>(transactions.findSourceKeys(accountId));
        keys.addAll(cashFlows.findSourceKeys(accountId));
        return keys;
    }
}
