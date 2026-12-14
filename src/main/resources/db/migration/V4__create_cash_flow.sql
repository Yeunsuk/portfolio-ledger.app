-- 종목과 상관없는 현금 흐름: 입금, 환전, 예탁금이용료
CREATE TABLE cash_flow (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    account_id      INTEGER NOT NULL REFERENCES account (id),
    flow_date       TEXT    NOT NULL,
    type            TEXT    NOT NULL,
    amount_krw      TEXT    NOT NULL,
    tax_krw         TEXT    NOT NULL,
    usd             TEXT    NOT NULL,
    source_key      TEXT    NOT NULL UNIQUE,
    import_batch_id INTEGER REFERENCES import_batch (id)
) STRICT;

CREATE INDEX cash_flow_import_batch ON cash_flow (import_batch_id);
