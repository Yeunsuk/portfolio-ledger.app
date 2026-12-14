package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.Account;
import com.yeunsuk.ledger.core.model.AccountType;
import java.util.List;

public interface AccountRepository {

    List<Account> findAll();

    /** 가져오기와 수동 입력이 들어가는 기본 계좌. */
    Account getDefault();

    /** 추가 계좌를 만든다. 기본 계좌는 바뀌지 않는다. */
    long add(String broker, AccountType type, String displayName);

    /** @throws java.util.NoSuchElementException 없는 계좌일 때 */
    void rename(long id, String displayName);
}
