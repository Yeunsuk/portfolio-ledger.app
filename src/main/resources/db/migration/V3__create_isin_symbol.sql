-- 나무 거래내역은 미국 종목을 티커가 아니라 ISIN으로 적는다. 사용자가 알려준 티커를 기억해 둔다.
CREATE TABLE isin_symbol (
    isin   TEXT NOT NULL PRIMARY KEY,
    symbol TEXT NOT NULL
) STRICT;
