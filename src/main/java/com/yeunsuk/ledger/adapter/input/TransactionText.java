package com.yeunsuk.ledger.adapter.input;

import static com.yeunsuk.ledger.adapter.input.InputText.date;
import static com.yeunsuk.ledger.adapter.input.InputText.number;
import static com.yeunsuk.ledger.adapter.input.InputText.orDefault;
import static com.yeunsuk.ledger.adapter.input.InputText.required;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import com.yeunsuk.ledger.core.port.FxRateLookup;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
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

    private static final Pattern SHORT_KR_CODE = Pattern.compile("\\d{1,5}");

    public static TransactionText of(Transaction t) {
        return new TransactionText(t.tradeDate().toString(), t.type().name(), t.symbol(), t.market().name(),
                t.currency(), t.quantity().toPlainString(), t.price().toPlainString(), t.amount().toPlainString(),
                t.fee().toPlainString(), t.tax().toPlainString(), t.fxRate().toPlainString(), t.memo());
    }

    /** @throws IllegalArgumentException 값이 잘못되었을 때. 메시지는 사용자에게 그대로 보여줄 수 있다 */
    public Transaction toTransaction(long id, long accountId, TransactionSource source, String sourceKey,
            FxRateLookup fxRates) {
        LocalDate date = date("거래일(tradeDate)", tradeDate);
        TransactionType transactionType = constant(TransactionType.class, "거래 유형", required("거래 유형(type)", type));
        Market tradeMarket = constant(Market.class, "시장", required("시장(market)", market));
        boolean trade = transactionType == TransactionType.BUY || transactionType == TransactionType.SELL;
        String tradeCurrency = orDefault(currency, tradeMarket.currency()).toUpperCase(Locale.ROOT);

        return new Transaction(id, accountId, date, transactionType,
                symbol(tradeMarket, required("종목 코드(symbol)", symbol)),
                tradeMarket,
                tradeCurrency,
                number("수량(quantity)", quantity),
                trade ? number("단가(price)", price) : numberOrZero("단가(price)", price),
                number("총액(amount)", amount),
                numberOrZero("수수료(fee)", fee),
                numberOrZero("세금(tax)", tax),
                fxRate(transactionType, tradeCurrency, date, fxRates),
                source, sourceKey, orDefault(memo, null));
    }

    private static BigDecimal numberOrZero(String label, String value) {
        return number(label, orDefault(value, "0"));
    }

    /** 환율을 비우면 환율 표에서 거래일 값을 찾는다. */
    private BigDecimal fxRate(TransactionType transactionType, String tradeCurrency, LocalDate date,
            FxRateLookup fxRates) {
        if (orDefault(fxRate, null) != null) {
            return number("환율(fxRate)", fxRate);
        }
        if (tradeCurrency.equals(Money.KRW)) {
            return BigDecimal.ONE;
        }
        if (transactionType == TransactionType.TRANSFER_IN) {
            throw new IllegalArgumentException("입고는 원래 매수 당시의 평균 환율(fxRate)을 직접 적어야 합니다");
        }
        return fxRates.rateOn(tradeCurrency, date).orElseThrow(() -> new MissingInfoException(
                List.of(new MissingInfo.FxRate(date))));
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
