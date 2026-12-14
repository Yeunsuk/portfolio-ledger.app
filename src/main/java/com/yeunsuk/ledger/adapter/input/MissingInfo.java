package com.yeunsuk.ledger.adapter.input;

import java.time.LocalDate;

/** 거래를 해석하는 데 모자란 정보. 사용자가 알려주면 다시 해석할 수 있다. */
public sealed interface MissingInfo {

    String message();

    record FxRate(LocalDate date) implements MissingInfo {

        @Override
        public String message() {
            return "환율(fxRate) 값이 없고 환율 표에도 " + date + " 환율이 없습니다";
        }
    }

    record Ticker(String isin, String name) implements MissingInfo {

        @Override
        public String message() {
            return "티커를 모르는 종목입니다: " + name + " (" + isin + ")";
        }
    }
}
