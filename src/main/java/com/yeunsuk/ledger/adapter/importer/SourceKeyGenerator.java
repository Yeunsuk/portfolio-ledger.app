package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.Transaction;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * 중복 방지 키를 만든다 (DESIGN.md 5.4). 같은 날 같은 값의 거래는 파일 안의 행 순서로 구분하므로,
 * 파일 하나에 인스턴스 하나를 쓰고 행 순서대로 호출해야 한다.
 */
class SourceKeyGenerator {

    private final Map<String, Integer> occurrences = new HashMap<>();

    String next(Transaction transaction, String code) {
        // 수수료·세금 조정은 amount가 항상 0이라 실제 금액으로 구분한다
        BigDecimal identifyingAmount = switch (transaction.type()) {
            case FEE -> transaction.fee();
            case TAX_ADJUST -> transaction.tax();
            default -> transaction.amount();
        };
        String content = String.join("\n", Long.toString(transaction.accountId()),
                transaction.tradeDate().toString(), transaction.type().name(), code,
                canonical(transaction.quantity()), canonical(identifyingAmount));
        return key(content);
    }

    String next(CashFlow flow) {
        return key(String.join("\n", Long.toString(flow.accountId()), flow.date().toString(),
                "CASH_" + flow.type().name(), canonical(flow.amountKrw()), canonical(flow.usd())));
    }

    /** 달러 이용료는 원화 금액이 환율에 따라 달라지므로 파일의 달러 금액으로 구분한다. */
    String nextUsdInterest(CashFlow flow, BigDecimal usd) {
        return key(String.join("\n", Long.toString(flow.accountId()), flow.date().toString(),
                "CASH_" + flow.type().name() + "_USD", canonical(usd)));
    }

    private String key(String content) {
        int occurrence = occurrences.merge(content, 1, Integer::sum);
        return sha256(content + "\n" + occurrence);
    }

    /** 파일마다 10과 10.00처럼 표기가 달라도 같은 값으로 본다. */
    private static String canonical(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // 모든 JDK가 SHA-256을 지원한다
        }
    }
}
