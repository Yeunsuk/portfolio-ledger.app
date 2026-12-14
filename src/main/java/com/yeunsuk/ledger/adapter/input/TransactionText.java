package com.yeunsuk.ledger.adapter.input;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/** 파일이나 입력 화면에서 받은 글자 그대로의 거래. 표준 CSV와 수동 입력이 같은 규칙을 쓴다 (DESIGN.md 7.1). */
public record TransactionText(
        String tradeDate,
        String type,
        String symbol,
        String market,
        String currency,
        String quantity,
        String price,
        String amount,
        String fee,
        String tax,
        String fxRate,
        String memo) {

    // 1E+05 같은 지수 표기는 엑셀이 자릿수를 잃은 값일 수 있어 받지 않는다
    private static final Pattern NUMBER = Pattern.compile("-?(\\d+|\\d{1,3}(,\\d{3})+)(\\.\\d+)?");
    private static final Pattern SHORT_KR_CODE = Pattern.compile("\\d{1,5}");

    public static TransactionText of(Transaction t) {
        return new TransactionText(t.tradeDate().toString(), t.type().name(), t.symbol(), t.market().name(),
                t.currency(), t.quantity().toPlainString(), t.price().toPlainString(), t.amount().toPlainString(),
                t.fee().toPlainString(), t.tax().toPlainString(), t.fxRate().toPlainString(), t.memo());
    }

    /** @throws IllegalArgumentException 값이 잘못되었을 때. 메시지는 사용자에게 그대로 보여줄 수 있다 */
    public Transaction toTransaction(long id, long accountId, TransactionSource source, String sourceKey) {
        LocalDate date = date(required("거래일(tradeDate)", tradeDate));
        TransactionType transactionType = constant(TransactionType.class, "거래 유형", required("거래 유형(type)", type));
        Market tradeMarket = constant(Market.class, "시장", required("시장(market)", market));
        boolean trade = transactionType == TransactionType.BUY || transactionType == TransactionType.SELL;
        boolean krw = tradeMarket.currency().equals(Money.KRW);

        return new Transaction(id, accountId, date, transactionType,
                symbol(tradeMarket, required("종목 코드(symbol)", symbol)),
                tradeMarket,
                orDefault(currency, tradeMarket.currency()).toUpperCase(Locale.ROOT),
                number("수량(quantity)", quantity, null),
                number("단가(price)", price, trade ? null : "0"),
                number("총액(amount)", amount, null),
                number("수수료(fee)", fee, "0"),
                number("세금(tax)", tax, "0"),
                number("환율(fxRate)", fxRate, krw ? "1" : null),
                source, sourceKey, orDefault(memo, null));
    }

    private static String orDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.strip();
    }

    private static String required(String label, String value) {
        String present = orDefault(value, null);
        if (present == null) {
            throw new IllegalArgumentException(label + " 값이 없습니다");
        }
        return present;
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("날짜는 yyyy-MM-dd 형식이어야 합니다: " + value, e);
        }
    }

    /** @param defaultValue 비어 있을 때 쓸 값. null이면 필수 */
    private static BigDecimal number(String label, String value, String defaultValue) {
        String present = required(label, orDefault(value, defaultValue));
        if (!NUMBER.matcher(present).matches()) {
            throw new IllegalArgumentException(label + " 값이 숫자가 아닙니다: " + present);
        }
        return new BigDecimal(present.replace(",", ""));
    }

    /** 엑셀이 숫자로 바꾼 국내 종목코드의 앞자리 0을 되살린다. */
    private static String symbol(Market market, String value) {
        if (market == Market.KR && SHORT_KR_CODE.matcher(value).matches()) {
            return "0".repeat(6 - value.length()) + value;
        }
        return value.toUpperCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String label, String value) {
        return Arrays.stream(type.getEnumConstants())
                .filter(constant -> constant.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 " + label + ": " + value));
    }
}
