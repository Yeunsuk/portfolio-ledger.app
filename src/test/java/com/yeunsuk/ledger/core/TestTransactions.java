package com.yeunsuk.ledger.core;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 테스트용 가짜 거래 생성기. */
public final class TestTransactions {

    public static final Account MAIN = new Account(1, "NH", AccountType.BROKERAGE, "나무-위탁", true);
    public static final Account SECOND = new Account(2, "NH", AccountType.ISA, "나무-ISA", false);

    public static final InstrumentKey SAMSUNG = new InstrumentKey(Market.KR, "005930");
    public static final InstrumentKey JNJ = new InstrumentKey(Market.US, "JNJ");
    public static final InstrumentKey SCHD = new InstrumentKey(Market.US, "SCHD");

    private TestTransactions() {
    }

    public static Transaction buy(long id, Account account, String date, InstrumentKey instrument,
            String quantity, String price, String amount, String fee, String fxRate) {
        return tx(id, account, date, TransactionType.BUY, instrument, quantity, price, amount, fee, "0", fxRate);
    }

    public static Transaction sell(long id, Account account, String date, InstrumentKey instrument,
            String quantity, String price, String amount, String fee, String tax, String fxRate) {
        return tx(id, account, date, TransactionType.SELL, instrument, quantity, price, amount, fee, tax, fxRate);
    }

    public static Transaction dividend(long id, Account account, String date, InstrumentKey instrument,
            String amount, String tax, String fxRate) {
        return tx(id, account, date, TransactionType.DIVIDEND, instrument, "0", "0", amount, "0", tax, fxRate);
    }

    public static Transaction split(long id, Account account, String date, InstrumentKey instrument,
            String addedQuantity, String fxRate) {
        return tx(id, account, date, TransactionType.SPLIT, instrument, addedQuantity, "0", "0", "0", "0", fxRate);
    }

    public static Transaction tx(long id, Account account, String date, TransactionType type,
            InstrumentKey instrument, String quantity, String price, String amount, String fee, String tax,
            String fxRate) {
        return new Transaction(id, account.id(), LocalDate.parse(date), type, instrument.symbol(),
                instrument.market(), instrument.market().currency(), dec(quantity), dec(price), dec(amount),
                dec(fee), dec(tax), dec(fxRate), TransactionSource.MANUAL, "test-" + id, null);
    }

    public static Money krw(String amount) {
        return new Money(dec(amount), "KRW");
    }

    public static Money usd(String amount) {
        return new Money(dec(amount), "USD");
    }

    public static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }
}
