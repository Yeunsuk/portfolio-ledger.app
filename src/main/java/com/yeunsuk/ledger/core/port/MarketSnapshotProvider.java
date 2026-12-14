package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.MarketSnapshot;

/** 평가에 쓸 현재가와 환율을 준다. 모르는 값은 넣지 않는다. */
public interface MarketSnapshotProvider {

    MarketSnapshot current();
}
