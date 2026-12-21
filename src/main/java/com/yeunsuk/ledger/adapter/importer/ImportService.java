package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.core.calc.CashBalanceCalculator;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.ImportBatch;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.port.CashFlowRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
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
    private final CashBalanceCalculator balances = new CashBalanceCalculator();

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
        return new ImportPreview(accountId, fileName, fromNamuh ? NamuhCsvParser.PROFILE : StandardCsvParser.PROFILE,
                rows, fromNamuh ? NamuhCsvParser.statedBalances(file) : List.of());
    }

    /**
     * 파일의 마지막 예수금과, 이 파일의 신규 행을 저장했다고 볼 때 같은 날까지 계산한 예수금을 비교한다.
     * 이 파일보다 앞선 기간을 가져오지 않았거나 같은 거래를 직접 입력해 두었으면 차이가 난다.
     */
    public List<BalanceCheck> balanceChecks(ImportPreview preview) {
        List<Transaction> ledger = new ArrayList<>(transactions.findAll());
        Map<String, CashFlow> repairs = interestRepairs(preview);
        List<CashFlow> flows = new ArrayList<>(cashFlows.findAll().stream()
                .map(flow -> repairs.getOrDefault(flow.sourceKey(), flow)).toList());
        preview.rows().stream().filter(row -> row.status() == Status.NEW).forEach(row -> {
            if (row.cashFlow() != null) {
                flows.add(row.cashFlow());
            } else {
                ledger.add(row.transaction());
            }
        });
        return preview.statedBalances().stream()
                .map(stated -> new BalanceCheck(stated, balances.balance(ledger, flows, preview.accountId(), stated.date())
                        .of(stated.currency())))
                .toList();
    }

    /** 확정하면 달러 금액을 채울, 이미 저장된 달러 이용료 수. 신규 행이 없어도 확정할 이유가 된다. */
    public int repairCount(ImportPreview preview) {
        return interestRepairs(preview).size();
    }

    /** 저장된 행에 달러 금액이 없는 달러 이용료. 중복 방지 키로 찾는다. */
    private Map<String, CashFlow> interestRepairs(ImportPreview preview) {
        Set<String> incomplete = cashFlows.findAll().stream()
                .filter(flow -> flow.accountId() == preview.accountId()
                        && flow.type() == CashFlowType.INTEREST && flow.usd().signum() == 0)
                .map(CashFlow::sourceKey)
                .collect(Collectors.toSet());
        return preview.rows().stream()
                .map(ImportRow::cashFlow)
                .filter(flow -> flow != null && flow.usd().signum() > 0 && incomplete.contains(flow.sourceKey()))
                .collect(Collectors.toMap(CashFlow::sourceKey, Function.identity()));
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
        int skipped = (int) preview.count(Status.SKIPPED);
        int duplicate = preview.rows().size() - unknown - skipped - fresh.size();
        int repaired = fillInterestUsd(preview);
        if (fresh.isEmpty()) {
            return new ImportResult(Optional.empty(), 0, duplicate, unknown, repaired);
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
        return new ImportResult(Optional.of(batchId), fresh.size(), duplicate, unknown, repaired);
    }

    /**
     * 달러 이용료는 예전에는 원화 금액만 저장했다. 같은 행을 다시 가져오면 저장된 행에 달러 금액을 채워
     * 예수금 계산이 맞게 한다. 원래 값이 없던 칸만 채우므로 여러 번 해도 결과가 같다.
     */
    private int fillInterestUsd(ImportPreview preview) {
        int filled = interestRepairs(preview).values().stream()
                .mapToInt(flow -> cashFlows.fillInterestUsd(preview.accountId(), flow.sourceKey(), flow.usd()))
                .sum();
        if (filled > 0) {
            log.info("달러 이용료 {}건에 달러 금액을 채웠습니다", filled);
        }
        return filled;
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
