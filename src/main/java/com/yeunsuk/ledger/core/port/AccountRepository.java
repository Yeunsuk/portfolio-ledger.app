package com.yeunsuk.ledger.core.port;

import com.yeunsuk.ledger.core.model.Account;
import java.util.List;

public interface AccountRepository {

    List<Account> findAll();

    /** 가져오기와 수동 입력이 들어가는 기본 계좌. */
    Account getDefault();
}
