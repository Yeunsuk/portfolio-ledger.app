package com.yeunsuk.ledger.adapter.input;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/** 사용자가 적은 글자를 값으로 바꾼다. 예외 메시지는 사용자에게 그대로 보여줄 수 있다. */
public final class InputText {

    // 1E+05 같은 지수 표기는 엑셀이 자릿수를 잃은 값일 수 있어 받지 않는다
    private static final Pattern NUMBER = Pattern.compile("-?(\\d+|\\d{1,3}(,\\d{3})+)(\\.\\d+)?");

    private InputText() {
    }

    public static String required(String label, String value) {
        String present = orDefault(value, null);
        if (present == null) {
            throw new IllegalArgumentException(label + " 값이 없습니다");
        }
        return present;
    }

    public static BigDecimal number(String label, String value) {
        String present = required(label, value);
        if (!NUMBER.matcher(present).matches()) {
            throw new IllegalArgumentException(label + " 값이 숫자가 아닙니다: " + present);
        }
        return new BigDecimal(present.replace(",", ""));
    }

    public static LocalDate date(String label, String value) {
        String present = required(label, value);
        try {
            return LocalDate.parse(present);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("날짜는 yyyy-MM-dd 형식이어야 합니다: " + present, e);
        }
    }

    static String orDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.strip();
    }
}
