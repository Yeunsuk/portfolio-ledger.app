-- 금액·수량·단가·환율은 부동소수로 바뀌지 않도록 모두 TEXT로 저장한다 (docs/DESIGN.md 5.1).
-- STRICT 테이블이라 선언한 형과 다른 값은 저장되지 않는다.

CREATE TABLE account (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    broker       TEXT    NOT NULL,
    type         TEXT    NOT NULL,
    display_name TEXT    NOT NULL,
    is_default   INTEGER NOT NULL CHECK (is_default IN (0, 1))
) STRICT;

-- 기본 계좌는 하나만 둘 수 있다
CREATE UNIQUE INDEX account_single_default ON account (is_default) WHERE is_default = 1;

INSERT INTO account (broker, type, display_name, is_default)
VALUES ('NH', 'BROKERAGE', '나무-위탁', 1);

CREATE TABLE import_batch (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    file_name         TEXT    NOT NULL,
    imported_at       TEXT    NOT NULL,
    transaction_count INTEGER NOT NULL,
    mapping_profile   TEXT    NOT NULL
) STRICT;

CREATE TABLE ledger_transaction (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    account_id      INTEGER NOT NULL REFERENCES account (id),
    trade_date      TEXT    NOT NULL,
    type            TEXT    NOT NULL,
    symbol          TEXT    NOT NULL,
    market          TEXT    NOT NULL,
    currency        TEXT    NOT NULL,
    quantity        TEXT    NOT NULL,
    price           TEXT    NOT NULL,
    amount          TEXT    NOT NULL,
    fee             TEXT    NOT NULL,
    tax             TEXT    NOT NULL,
    fx_rate         TEXT    NOT NULL,
    source          TEXT    NOT NULL,
    source_key      TEXT    NOT NULL UNIQUE,
    memo            TEXT,
    import_batch_id INTEGER REFERENCES import_batch (id)
) STRICT;

CREATE INDEX ledger_transaction_import_batch ON ledger_transaction (import_batch_id);
