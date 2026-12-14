package com.yeunsuk.ledger.adapter.importer;

import java.util.Optional;

/**
 * @param batchId   새로 저장한 거래가 없으면 빈 값
 * @param saved     저장한 거래 수
 * @param duplicate 이미 있어서 저장하지 않은 거래 수
 * @param unknown   해석하지 못해 저장하지 않은 행 수
 */
public record ImportResult(Optional<Long> batchId, int saved, int duplicate, int unknown) {
}
