package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** 화면 표시용 변환. 템플릿에서 {@code @fmt}로 쓴다. 반올림은 여기서만 한다. Optional이 비어 있으면 "—"를 보여준다. */
@Component("fmt")
public class Formats {

    private static final String UNKNOWN = "—";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public String money(Object value) {
        return unwrap(value).map(v -> format((Money) v, false)).orElse(UNKNOWN);
    }

    /** 원장에 적힌 값을 반올림하지 않고 그대로 보여준다. */
    public String amount(BigDecimal amount, String currency) {
        boolean krw = currency.equals(Money.KRW);
        String digits = decimal(krw ? "#,##0.##########" : "#,##0.00########", amount.abs(), 10);
        return (amount.signum() < 0 ? "-" : "") + (krw ? digits + "원" : "$" + digits);
    }

    /** 이익이면 +를 붙인다. */
    public String signed(Object value) {
        return unwrap(value).map(v -> format((Money) v, true)).orElse(UNKNOWN);
    }

    /** 부호에 맞는 CSS 클래스. */
    public String tone(Object value) {
        return unwrap(value)
                .map(v -> v instanceof Money money ? money.amount() : (BigDecimal) v)
                .map(amount -> amount.signum() > 0 ? "up" : amount.signum() < 0 ? "down" : "")
                .orElse("");
    }

    public String percent(Object ratio) {
        return unwrap(ratio)
                .map(v -> decimal("#,##0.00", ((BigDecimal) v).movePointRight(2), 2) + "%")
                .orElse(UNKNOWN);
    }

    public String quantity(BigDecimal quantity) {
        return decimal("#,##0.##########", quantity, 10);
    }

    public String rate(Object fxRate) {
        return unwrap(fxRate).map(v -> decimal("#,##0.00", (BigDecimal) v, 2) + "원").orElse(UNKNOWN);
    }

    public String dateTime(Instant instant) {
        return DATE_TIME.format(instant.atZone(ZoneId.systemDefault()));
    }

    public String market(Market market) {
        return switch (market) {
            case KR -> "국내";
            case US -> "미국";
        };
    }

    public String type(TransactionType type) {
        return switch (type) {
            case BUY -> "매수";
            case SELL -> "매도";
            case DIVIDEND -> "배당";
            case FEE -> "수수료";
            case TAX_ADJUST -> "세금 조정";
            case SPLIT -> "액면분할";
            case TRANSFER_IN -> "입고";
            case TRANSFER_OUT -> "출고";
        };
    }

    public String cashFlowType(CashFlowType type) {
        return switch (type) {
            case DEPOSIT -> "입금";
            case EXCHANGE -> "환전";
            case INTEREST -> "예탁금이용료";
        };
    }

    public String accountType(AccountType type) {
        return switch (type) {
            case BROKERAGE -> "위탁";
            case PENSION_SAVINGS -> "연금저축";
            case ISA -> "ISA";
        };
    }

    public String quoteSource(QuoteSource source) {
        return switch (source) {
            case MANUAL -> "직접 입력";
            case ECOS -> "한국은행";
            case DATA_GO_KR -> "공공데이터포털";
            case NAMUH_PLUG -> "나무 PLUG";
        };
    }

    public String source(TransactionSource source) {
        return switch (source) {
            case FILE -> "파일";
            case MANUAL -> "수동";
            case BROKER_API -> "증권사";
        };
    }

    private static Optional<?> unwrap(Object value) {
        return value instanceof Optional<?> optional ? optional : Optional.ofNullable(value);
    }

    private static String format(Money money, boolean plusSign) {
        boolean krw = money.currency().equals(Money.KRW);
        BigDecimal rounded = money.amount().setScale(krw ? 0 : 2, RoundingMode.HALF_UP);
        String digits = decimal(krw ? "#,##0" : "#,##0.00", rounded.abs(), krw ? 0 : 2);
        String sign = rounded.signum() < 0 ? "-" : plusSign && rounded.signum() > 0 ? "+" : "";
        return sign + (krw ? digits + "원" : "$" + digits);
    }

    private static String decimal(String pattern, BigDecimal value, int scale) {
        // DecimalFormat은 스레드에 안전하지 않아 매번 만든다
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.ROOT))
                .format(value.setScale(scale, RoundingMode.HALF_UP));
    }
}
