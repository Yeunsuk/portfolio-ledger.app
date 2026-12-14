package com.yeunsuk.ledger.adapter.price;

import com.yeunsuk.ledger.core.model.MarketSnapshot;
import com.yeunsuk.ledger.core.port.MarketSnapshotProvider;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 시세·환율 입력(M4)이 생기기 전까지 쓰는 구현. 아는 시세가 없다. */
@Component
class EmptyMarketSnapshotProvider implements MarketSnapshotProvider {

    @Override
    public MarketSnapshot current() {
        return new MarketSnapshot(Map.of(), Map.of());
    }
}
