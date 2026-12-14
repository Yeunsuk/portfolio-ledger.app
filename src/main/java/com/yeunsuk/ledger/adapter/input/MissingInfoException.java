package com.yeunsuk.ledger.adapter.input;

import java.util.List;
import java.util.stream.Collectors;

/** 정보가 모자라 거래를 해석하지 못했을 때. */
public class MissingInfoException extends IllegalArgumentException {

    private final transient List<MissingInfo> missing;

    public MissingInfoException(List<MissingInfo> missing) {
        super(missing.stream().map(MissingInfo::message).collect(Collectors.joining(", ")));
        this.missing = List.copyOf(missing);
    }

    public List<MissingInfo> missing() {
        return missing;
    }
}
