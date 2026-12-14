-- 현재가와 환율. 날짜마다 하나씩 두고, 같은 날짜를 다시 입력하면 덮어쓴다.

CREATE TABLE price_quote (
    market      TEXT NOT NULL,
    symbol      TEXT NOT NULL,
    quote_date  TEXT NOT NULL,
    price       TEXT NOT NULL,
    source      TEXT NOT NULL,
    recorded_at TEXT NOT NULL,
    PRIMARY KEY (market, symbol, quote_date)
) STRICT;

CREATE TABLE fx_rate (
    currency    TEXT NOT NULL,
    rate_date   TEXT NOT NULL,
    rate        TEXT NOT NULL,
    source      TEXT NOT NULL,
    recorded_at TEXT NOT NULL,
    PRIMARY KEY (currency, rate_date)
) STRICT;
