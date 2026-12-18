# portfolio-ledger 설계서 (v0.11)

> 저장소 이름: `portfolio-ledger` — 거래 원장(ledger)만 저장하고 나머지는 모두 계산한다는 설계 원칙에서 따온 이름

> 이전 버전(배당 재투자 프로그램)에서 자동 매수, 재투자 판단, 모의 계좌, 스케줄러 기능을 모두 뺀 **읽기 전용** 프로그램이다.

**v0.11 변경 요약**

- 달러 환율 자동 조회: 한국은행 ECOS (8.2.1)
- 국내 주식 현재가 자동 조회: 공공데이터포털 금융위원회 주식시세 (8.2.2)

**v0.10 변경 요약**

- Dockerfile과 배포 파일 구현. 앱 저장소 `deploy/`에 자리표시자로 된 원본을 두고 서버의 `server-config/ledger/`에 복사한다 (11장)
- DB 백업·스냅샷을 두지 않는다. 거래내역은 증권사에서 다시 받을 수 있다 (11장)

**v0.9 변경 요약**

- 입금, 환전, 예탁금이용료를 CashFlow로 저장하고 계산한다 (5.2, 6장, 7.2, 9장)
- 나무 국내 매수(코스피매수) 추가 (7.2)

**v0.8 변경 요약**

- 나무 거래내역 CSV 형식 확정 (7.2). YAML 매핑 대신 형식별 파서를 쓰고 자동으로 구분한다 (7장)
- 미리보기에서 모자란 티커와 환율을 채우는 기능 추가 (7장, 9장)

**v0.7 변경 요약**

- 시세·환율 저장과 평가 규칙 확정: 가장 최근 값 사용, 액면분할 전 가격 제외 (6장, 8.2)
- 거래에 환율이 없으면 환율 표의 거래일 값을 쓴다. 가까운 날짜로 대신하지 않는다 (7.1)
- 설정 화면과 계좌 선택 추가 (5.3, 9장)

**v0.6 변경 요약**

- 현재가나 환율을 모르면 평가액과 총손익을 0이 아니라 "모름"으로 둔다 (6장, 9장)
- 화면 공통 규칙 추가 (9장)
- 다른 사이트의 변경 요청 차단, 기본 접속 주소 제한 (10장, 11장)

**v0.5 변경 요약**

- 표준 CSV 형식 확정 (7.1)
- FEE와 TAX_ADJUST의 sourceKey는 `amount` 대신 `fee`, `tax`로 만든다 (5.4)

**v0.4 변경 요약**

- 입고·출고·수수료·세금 조정의 계산 규칙 추가. 매수 `tax`와 배당 `fee`는 0만 허용 (6장)
- Spring Boot 3 → 4.1 (2장). 3.5의 무료 지원이 끝났고 다른 프로젝트와 버전 계열을 맞춘다

**v0.3 변경 요약**

- 데이터 접근: JPA 대신 `JdbcClient` + Flyway. SQLite에서 금액·수량·환율은 TEXT로 저장 (2장, 5.1)
- 화면: htmx 추가 (2장, 9장)
- 원화 원가(`costKrw`)를 달러 원가와 함께 추적. 원화 실현손익, 배당 원화 환산, 순투입원금, 액면분할 규칙 명시 (6장)
- sourceKey는 가져올 때 한 번만 만든다 (5.4)
- 홈서버 배포·운영 장 신설: 포트, Tailscale 전용, 데이터 위치, 백업, 메모리 제한, 모니터링 (11장)
- 시세 자동 조회는 스케줄러 없이 요청 시 갱신 + 하루 캐시 (8.2)
- CI/CD: 다른 프로젝트의 deploy.yml 구조를 따라 테스트 → GHCR 푸시 → Tailscale 경유 SSH 배포. compose·deploy.sh는 `server-config`에 둔다 (11.1)

> `<LAN_IP>`, `<TAILSCALE_IP>` 같은 `<...>` 값은 서버 정보라 저장소에 적지 않는다. 실제 값은 Git에서 제외한 `docs/server.local.md`에 둔다.

## 1. 목적과 범위

증권사 거래내역 파일을 넣거나 증권사 API로 동기화하면, 보유 현황과 실제 손익, 배당을 한 화면에서 보여준다. 국내주식과 미국주식(ETF 포함)을 함께 다루며, 모든 합계는 **원화 기준**으로 보여준다.

**핵심 질문 (이 프로그램이 답해야 하는 것)**

1. 지금 종목별로 몇 주를 얼마에 들고 있고, 평가손익은 얼마인가?
2. 지금까지 받은 배당(세후)과 매도 손익을 합치면 **실제로** 얼마를 벌었나? (원화 기준. 미국 종목은 달러 기준도 함께)
3. 월별로 배당이 얼마나 들어왔고, 원금 대비 배당수익률은 얼마인가?

**하는 것**

- 거래내역 파일(CSV, XLSX) 가져오기, 수동 입력·수정
- 증권사 API에서 잔고·거래내역 읽어오기 (2단계)
- 보유 현황, 손익, 배당 분석 화면

**하지 않는 것 (명시적 제외)**

- 주문(매수·매도) 기능 일체. 증권사 API도 **조회 권한만** 쓴다.
- 자동 재투자, 투자 추천, 세금 신고서 작성
- 다중 사용자, 로그인, 모바일 앱 (여러 계좌는 지원한다. 다중 사용자와는 다르다)
- 인터넷 공개 (Tailscale 내부 전용. 11장)

## 2. 사용 환경과 기술 선택

| 항목 | 선택 | 이유 |
| --- | --- | --- |
| 언어 | Java 21 | 사용자가 Java/Kotlin에 익숙함, 과제 코드의 Money 등 재사용 가능 |
| 프레임워크 | Spring Boot 4.1 | 웹 화면, 파일 업로드, DB 연동을 한 번에 해결. 다른 프로젝트와 같은 스택이라 Dockerfile·배포 방식 재사용 |
| 화면 | Thymeleaf + htmx + Chart.js (서버 렌더링) | 프런트엔드 빌드 도구 없이 단순하게. 정렬·행 펼치기·미리보기 갱신은 htmx로 부분 렌더링 |
| DB | SQLite (파일 1개) | 개인용, 별도 DB 컨테이너 불필요, 설치·관리가 간단함 |
| 데이터 접근 | Spring `JdbcClient` + Flyway (JPA/Hibernate 쓰지 않음) | SQLite는 Hibernate 공식 방언이 아니라 커뮤니티 방언이 필요하고 날짜·ID 생성에서 문제가 생기기 쉽다. 테이블이 적어 SQL 직접 작성이 더 단순 |
| 빌드 | Gradle (Wrapper 포함) | |
| 실행 | PC에서 개발, 홈서버(Linux, Docker)에서 상시 실행 | 홈서버에서 이미 Docker로 서비스를 운영 중 (11장) |
| 테스트 | JUnit 5 | |
| CI/CD | GitHub Actions + GHCR(비공개) + Tailscale | 홈서버에서 빌드하지 않고, 포트포워딩 없이 tailnet으로 배포 (11.1) |

## 3. 기능 목록

| ID | 기능 | 단계 | 설명 |
| --- | --- | --- | --- |
| F1 | 거래내역 파일 가져오기 | 1 | CSV/XLSX 업로드 → 미리보기 → 확정. 같은 거래 중복 입력 방지 |
| F2 | 거래 수동 입력·수정·삭제 | 1 | 파일에 없는 거래(입고, 액면분할 등) 보정용 |
| F3 | 보유 현황 | 1 | 종목별 수량, 평균단가, 현재가, 평가손익, 비중. 국내·미국 종목을 한 표에 원화로 표시 |
| F4 | 손익 요약 | 1 | 평가손익 + 실현손익 + 세후 배당 = 총손익. 원화 기준, 미국 종목은 주가 손익과 환차손익으로 분리 |
| F5 | 배당 분석 | 1 | 월별 배당 막대 차트, 종목별 누적 배당, 원금 대비 배당수익률(YoC) |
| F6 | 시세·환율 입력 | 1 | 현재가와 환율을 수동 입력 또는 CSV로 갱신 |
| F7 | 시세·환율 자동 조회 | 2 | 외부 API에서 현재가·환율 가져오기. 스케줄러 없이 요청 시 갱신 (8.2) |
| F8 | 증권사 동기화 | 2 | 증권사 Open API로 잔고·거래내역 읽기 (조회 전용) |
| F9 | 재투자 추정 표시 | 3 | 배당 입금 후 N일 안에 같은 종목을 배당액 이하로 산 거래에 "재투자 추정" 표시 (분석만) |
| F10 | 잔고 대조 | 3 | 증권사 잔고와 프로그램 계산 수량이 다르면 경고 |

## 4. 아키텍처

포트와 어댑터(헥사고날) 구조. **계산 코어는 순수 Java**이고, 파일·API·DB·화면은 바깥 어댑터로 둔다. 증권사를 바꾸면 어댑터 하나만 새로 만든다.

```mermaid
flowchart LR
    subgraph IN["입력 어댑터"]
        CSV["파일 임포터<br>(CSV/XLSX + 컬럼 매핑)"]
        BRK["증권사 어댑터<br>(BrokerClient 구현)"]
        MAN["수동 입력"]
    end
    subgraph CORE["코어 (순수 Java, 외부 의존 없음)"]
        LED["Ledger<br>거래 원장"]
        CALC["PortfolioCalculator<br>보유·손익 계산"]
        DIV["DividendAnalyzer<br>배당 분석"]
    end
    subgraph OUT["출력·저장"]
        DB[("SQLite")]
        WEB["웹 화면<br>(Thymeleaf + htmx + Chart.js)"]
    end
    PRICE["시세·환율 제공자<br>(수동 / API)"]
    CSV & BRK & MAN --> LED
    LED <--> DB
    LED --> CALC & DIV
    PRICE --> CALC
    CALC & DIV --> WEB
```

**원칙**

- 저장하는 원본은 **거래(Transaction)와 현금 흐름(CashFlow)뿐**이다(시세·환율은 평가용 참고값). 보유 수량, 평균단가, 손익은 저장하지 않고 매번 원장에서 계산한다. 그래야 거래 하나를 고쳤을 때 전체가 자동으로 맞는다.
- 계산 코어는 Spring, DB, 파일을 모른다. 테스트를 코어에 집중한다.

**패키지 구성 (예시)**

```
com.<name>.ledger
├── core
│   ├── model        Money, Account, Transaction, Instrument, Holding, ProfitSummary ...
│   ├── calc         PortfolioCalculator, DividendAnalyzer
│   └── port         BrokerClient, MarketQuotesProvider, PriceQuoteRepository, FxRateRepository, TransactionRepository, AccountRepository, ImportBatchRepository (인터페이스)
├── adapter
│   ├── importer     ImportService, CsvFile, StandardCsvParser, NamuhCsvParser, SourceKeyGenerator
│   ├── input        TransactionText (CSV와 입력 화면이 함께 쓰는 해석 규칙)
│   ├── broker       (2단계) NamuhPlugClient ...
│   ├── price        MarketQuotesProvider 구현. 저장된 최신 시세·환율을 읽는다. (2단계) API 조회
│   └── persistence  JdbcClient 기반 SQLite 저장소, Flyway 마이그레이션(db/migration)
└── web              컨트롤러, 화면 템플릿
```

## 5. 데이터 모델

### 5.1 Transaction (유일한 원본 데이터)

| 필드 | 형 | 설명 |
| --- | --- | --- |
| id | long | 내부 ID |
| accountId | long | 소속 계좌 (Account 참조) |
| tradeDate | LocalDate | 거래일 (배당은 입금일). 증권사 내역에 찍힌 한국 날짜 그대로 |
| type | enum | BUY, SELL, DIVIDEND, FEE, TAX_ADJUST, SPLIT, TRANSFER_IN, TRANSFER_OUT |
| symbol | String | 종목 코드 (JNJ, 005930 ...). **반드시 문자열**. 국내 코드의 앞자리 0을 보존 |
| market | enum | US, KR |
| currency | String | 거래 통화 (USD, KRW) |
| quantity | BigDecimal | 수량 (소수점 주식 대비 BigDecimal). SPLIT은 분할로 늘어난 주식 수 (병합이면 음수) |
| price | BigDecimal | 단가 (거래 통화) |
| amount | BigDecimal | 총액 (거래 통화, 수수료·세금 제외). 배당은 **세전** 금액. SPLIT은 0 |
| fee | BigDecimal | 수수료 |
| tax | BigDecimal | 세금 (배당 원천징수, 매도 제세금) |
| fxRate | BigDecimal | 거래 당시 원화 환율. KRW 거래는 1. USD 거래는 파일에 있으면 그 값, 없으면 환율 표에서 채움 |
| source | enum | FILE, MANUAL, BROKER_API |
| sourceKey | String | 중복 방지 키 (5.4). 생성 후 바뀌지 않음 |
| memo | String? | |

**저장 형식 (SQLite)**

- SQLite는 `NUMERIC`/`DECIMAL`로 선언해도 값을 REAL(부동소수)로 바꿔 저장할 수 있다. 그래서 **금액·수량·단가·환율 컬럼은 모두 TEXT**로 선언하고, `BigDecimal.toPlainString()`으로 쓰고 `new BigDecimal(text)`로 읽는다.
- 날짜는 `yyyy-MM-dd` TEXT, 시각은 ISO-8601 TEXT로 저장한다.
- 정렬·합계는 DB에서 하지 않고 코어에서 계산한다 (TEXT 금액은 SQL로 더하면 안 된다).
- 저장소 테스트에 "0.1 + 0.2처럼 부동소수로 깨지는 값이 그대로 왕복되는지" 확인하는 케이스를 넣는다.

### 5.2 기타

| 엔티티 | 내용 |
| --- | --- |
| Account | id, 증권사(예: NH), 계좌 유형(위탁, 연금저축, ISA 등), 표시 이름, 기본 계좌 여부 |
| Instrument | symbol, 이름, market, currency, 배당 주기(월/분기, 선택) |
| PriceQuote | market, symbol, 날짜, 가격, 출처, 입력·조회 시각. 종목과 날짜마다 하나 |
| FxRate | 날짜, 통화(USD), 원화 환율, 출처, 입력·조회 시각. 통화와 날짜마다 하나 |
| CashFlow | 계좌, 날짜, 종류(DEPOSIT 입금, EXCHANGE 환전, INTEREST 예탁금이용료), 원화 금액, 세금, 받은 달러, sourceKey |
| ImportBatch | 파일 이름, 가져온 시각, 건수, 매핑 프로필 (가져오기 되돌리기용) |

### 5.3 계좌 정책 (하나로 시작, 확장 전제)

- 지금은 계좌가 하나다. 처음 실행할 때 기본 계좌 하나("나무-위탁")를 자동으로 만들고, 가져오기와 수동 입력은 기본 계좌로 들어간다.
- 모든 거래는 `accountId`를 가진다. 계산 코어는 계좌 목록을 받아 **계좌별 결과와 전체 합계**를 모두 계산할 수 있게 만든다(지금은 계좌가 하나라 둘이 같다).
- 계좌가 하나뿐이면 화면에서 계좌 선택 메뉴를 숨긴다. 두 번째 계좌를 추가하면 거래 입력, 가져오기, 거래내역 필터에 자동으로 나타난다. 이미 저장한 거래의 계좌는 바꿀 수 없다.
- 연금저축, ISA처럼 세금 규칙이 다른 계좌는 Account의 계좌 유형으로 구분해, 나중에 세금 계산을 계좌 유형별로 바꿀 수 있게 한다.

### 5.4 중복 방지

`sourceKey = hash(accountId, tradeDate, type, symbol, quantity, amount, 같은 날 같은 값의 순번)`.
같은 파일을 두 번 올리거나 기간이 겹치는 파일을 올려도 같은 거래는 한 번만 들어간다. 증권사 API가 거래번호를 주면 그것을 쓴다.

- sourceKey는 **가져올 때 한 번만 만들고 저장**한다. 거래를 수동으로 고쳐도 다시 계산하지 않는다. 다시 계산하면 같은 파일을 또 올렸을 때 고친 거래가 중복으로 들어간다.
- FEE와 TAX_ADJUST는 `amount`가 항상 0이라 `amount` 자리에 각각 `fee`, `tax`를 넣는다. 그러지 않으면 같은 날 금액이 다른 수수료가 중복으로 처리된다.
- 숫자는 `10`과 `10.00`을 같은 값으로 보고 키를 만든다.
- 수동 입력 거래(MANUAL)는 UUID를 sourceKey로 쓴다.
- 순번은 파일 안에서 원래 행 순서대로 매긴다. 같은 증권사 내보내기는 행 순서가 일정하다고 가정하고, 임포터 테스트에서 겹치는 기간의 두 파일로 확인한다.

## 6. 계산 규칙

모든 금액은 BigDecimal. 통화가 다른 금액끼리는 더하지 않는다(과제 코드의 Money 재사용).

**기본 통화는 원화(KRW)다.** 종목 하나의 계산은 그 종목의 거래 통화로 하고, 여러 종목을 합칠 때(대시보드, 전체 합계, 비중)는 항상 원화로 환산한 뒤 더한다. 달러 금액은 미국 종목의 상세 정보로만 함께 보여준다.

**원가는 두 벌로 추적한다.** Holding은 거래 통화 원가(`cost`, 미국 종목은 달러)와 원화 원가(`costKrw`)를 함께 들고 있다. 매수할 때 `costKrw += (금액 + 수수료) × 그 거래의 fxRate`로 쌓고, 매도할 때는 두 원가를 **같은 비율**로 차감한다. 국내 종목은 두 값이 같다.

| 항목 | 계산 |
| --- | --- |
| 평균단가 | **이동평균법**. 매수 시 원가 += 금액 + 수수료, 수량 += 수량. 매도 시 원가를 수량 비율만큼 차감 (`cost`, `costKrw` 모두) |
| 매수 당시 평균 환율 | `costKrw ÷ cost` (미국 종목) |
| 실현손익 (거래 통화) | 매도금액 − 수수료 − 세금 − (평균단가 × 매도수량) |
| 실현손익 (원화) | (매도금액 − 수수료 − 세금) × 매도일 fxRate − 이번 매도로 차감된 `costKrw` |
| 평가손익 (거래 통화) | 보유수량 × 현재가 − 남은 `cost` |
| 평가손익 (원화) | 보유수량 × 현재가 × 현재 환율 − 남은 `costKrw` |
| 세후 배당 | amount − tax (배당 거래) |
| 세후 배당 (원화) | (amount − tax) × **입금일** fxRate |
| 액면분할 (SPLIT) | 수량 += quantity, `cost`·`costKrw`는 그대로. 평균단가만 바뀐다 |
| 총손익 | 평가손익 + 실현손익 + 누적 세후 배당 (원화는 각 항목의 원화 값을 더한다) |
| 순투입원금 | 누적 매수 원가 (수수료 포함, 원화) = 현재 남은 `costKrw` + 지금까지 매도로 차감된 `costKrw`. 입고 원가는 포함하고, 출고로 차감된 원가는 뺀다 |
| 수익률 | 총손익 ÷ 순투입원금 (단순 수익률). 기간 수익률(XIRR)은 3단계 선택 기능 |
| 배당수익률(YoC) | 최근 12개월 세후 배당 ÷ 현재 보유 원가. 전체 YoC는 원화(`costKrw` 합), 종목별은 거래 통화 기준 |
| 원화 환산 | 원가·실현·배당은 **거래 당시 환율**, 평가액은 **현재 환율**로 환산. 국내 종목은 환율 1, 환차손익 0 |

**입고·출고·수수료·세금 조정**

| 유형 | 계산 | 입력 방법 |
| --- | --- | --- |
| TRANSFER_IN (입고) | 매수와 같다. `cost` += amount + fee, `costKrw` += (amount + fee) × fxRate, 수량 += quantity | `amount`는 원래 취득 원가, `fxRate`는 원래 매수 당시 평균 환율. `tax`는 0 |
| TRANSFER_OUT (출고) | `cost`·`costKrw`를 수량 비율만큼 차감. 실현손익은 없고 순투입원금에서도 빠진다 | `amount`는 계산에 쓰지 않는다. `fee`·`tax`는 0으로 두고, 출고 수수료는 FEE 거래로 따로 넣는다 |
| FEE (수수료) | 실현손익 −= fee. 원화는 fee × 거래일 fxRate | `fee`에 양수로 기록. `amount`·`tax`는 0 |
| TAX_ADJUST (세금 조정) | 실현손익 −= tax. 원화는 tax × 거래일 fxRate | `tax`에 기록. 추가 납부는 양수, 환급은 음수. `amount`·`fee`는 0 |

- 계좌 사이에 옮긴 종목은 한쪽에 TRANSFER_OUT, 다른 쪽에 TRANSFER_IN을 넣는다. 출고한 원가와 환율을 그대로 입고에 넣으면 전체 합계는 옮기기 전과 같다.
- FEE와 TAX_ADJUST도 종목 코드가 있어야 하며 그 종목의 실현손익에 들어간다. 세후 배당과 YoC는 바뀌지 않는다. 환차손익 분리에서는 원가가 없으므로 "주가 손익" 쪽에 넣는다.
- 매수의 `tax`와 배당의 `fee`는 위 계산식에 들어가지 않으므로 0만 허용한다. 매수 비용은 `fee`, 배당에서 차감된 금액은 `tax`에 기록한다.

**환차손익 분리 (미국 종목, 보유분)**

원화 평가손익 = (달러 평가손익 × 현재 환율) + (남은 달러 원가 × (현재 환율 − 매수 당시 평균 환율)).
앞 항이 "주가 손익", 뒤 항이 "환차손익"이다. 실현분은 같은 식에서 현재 환율 대신 매도일 환율을 쓴다.

**시장별 세금·비용 규칙**

| 구분 | 국내주식 (KR) | 미국주식 (US) |
| --- | --- | --- |
| 거래 통화 | KRW | USD |
| 매도 시 | 증권거래세를 `tax`에 기록 | SEC fee 등 제비용을 `fee` 또는 `tax`에 기록 |
| 배당 | 배당소득세 원천징수분을 `tax`에 기록 | 미국 원천징수분을 `tax`에 기록 |
| 환율 | 1 (환산 없음) | 거래일 환율 (배당은 입금일 환율) |

세율은 코드에 고정하지 않는다. 실제로 원천징수된 **금액**을 거래내역에서 그대로 받아 기록한다. 세율이 바뀌거나 계좌 유형(연금저축 등)에 따라 달라도 계산이 틀어지지 않게 하기 위함이다.

**입금·환전·예탁금이용료**

| 종류 | 계산 |
| --- | --- |
| 입금 | 누적 입금액으로 보여준다. 손익이 아니다 |
| 환전 손익 | 받은 달러 × 현재 환율 − 환전에 쓴 원화. 이미 주식을 산 달러도 포함한다 |
| 예탁금이용료 | 증권사가 예수금에 붙여 주는 이자. 세금을 뺀 금액을 **수익**으로 보고 총손익과 수익률에 더한다 |

- 환전 손익은 **총손익에 더하지 않는다**. 해외 종목의 원화 원가가 환전 환율로 계산되어 같은 이익이 환차손익에 이미 들어 있다. 더하면 두 번 센다.
- 주식을 사지 않고 남은 달러의 환차손익은 총손익에 들어 있지 않다. 남은 돈 자체는 아래 예수금으로 총자산에 들어간다.

**예수금과 총자산**

예수금은 따로 저장하지 않고 원장으로 계산한다(`CashBalanceCalculator`). 규칙은 나무 파일의 "거래후예수금", "거래후외화예수금"과 같고, 실제 내보내기 파일의 마지막 잔액과 원 단위, 센트 단위까지 일치하는 것을 확인했다.

| 기록 | 원화 | 달러 |
| --- | --- | --- |
| 입금 | + 입금액 | |
| 환전 | − 쓴 원화 | + 받은 달러 |
| 원화 예탁금이용료 | + 세후 금액 | |
| 달러 예탁금이용료 | | + 세전 달러 (원화로 적힌 세금은 예수금에서 빠지지 않는다) |
| 매수 | 거래 통화로 − (금액 + 수수료) | |
| 매도, 배당, 수수료, 세금 조정 | 거래 통화로 + (금액 − 수수료 − 세금). 세금 출금은 줄고 환급은 는다 | |
| 액면분할, 입고, 출고 | 변화 없음 | |

- 대시보드에 예수금(원화 + 달러 × 현재 환율)과 **총자산 = 주식 평가액 + 예수금**을 보여 준다. 증권사 앱의 총자산과 같은 기준이다. 달러가 있는데 환율을 모르면 빈 값이다.
- 수익률과 총손익은 그대로다. 예수금은 아직 투자하지 않은 돈이라 손익이 아니다.
- 가져오기 미리보기에서 통화마다 파일의 마지막 예수금과, 신규 행을 저장했다고 볼 때 같은 날까지 계산한 예수금을 비교해 보여 준다. 앞선 기간을 안 가져왔거나 같은 거래를 직접 입력해 두었으면 차이가 난다.
- 출금 기록 종류는 아직 없다. 출금이 생기면 예수금이 그만큼 크게 나온다.

**해외 배당 원천징수 (추정)**

- 나무 파일의 해외 배당은 세후 금액만 있다. 배당 화면의 연도별 표는 `tax`가 0인 미국 배당의 세금을 한미 조세조약 원천징수율 15%로 추정한다: 세금 = 세후 × 15 ÷ 85. 추정이 섞인 칸에는 *를 붙인다.
- 세금이 적힌 배당(직접 입력, 국내 배당)은 그 값을 쓴다. 저장된 거래는 바꾸지 않는다. 세후 배당, 총손익, YoC도 그대로다.
- 배당 일부가 원금 반환(ROC)인 종목(예: 커버드콜 ETF)은 실제 세금이 더 적어 추정이 크게 나온다. 단수주 매각대금도 배당으로 저장되어 있어 아주 작은 금액이 함께 추정된다.

**시세나 환율을 모를 때**

- 보유 종목의 현재가나 환율이 없으면 그 종목과 합계의 평가액, 평가손익, 총손익, 수익률은 빈 값이다. 0으로 채우면 손실처럼 보인다.
- 원가, 실현손익, 배당은 시세와 상관없으므로 그대로 계산한다.
- 기준일이 마지막 액면분할보다 이른 가격은 모르는 것으로 본다. 분할 뒤 수량에 곱하면 평가액이 몇 배로 틀어진다.

## 7. 파일 가져오기 (F1)

증권사마다 거래내역 형식이 달라서 **형식마다 파서를 하나씩** 둔다. 어떤 형식인지는 머리글을 보고 자동으로 정한다.

열 이름만 바꾸는 YAML 매핑은 쓰지 않는다. 나무 파일은 수수료를 금액 차이로 구하고, 환율을 다른 행에서 찾고, 행 순서를 뒤집어야 해서 열 이름 매핑만으로는 읽을 수 없다.

- 확인하지 못한 거래구분은 **건너뛰지 말고** 미리보기 화면에 "알 수 없음"으로 보여준다. 사용자가 확인하고 확정한다.
- 매핑과 상관없이 쓸 수 있는 **표준 CSV 형식**(5.1 필드 그대로)도 지원한다.
- 종목코드와 금액은 **항상 문자열로** 읽는다. 국내 코드는 6자리로 0을 채워 복원하고, 금액은 천 단위 쉼표를 없애고 `BigDecimal`로 바꾼다.
- 티커나 환율이 모자라면 미리보기에서 바로 적고 다시 읽을 수 있다. 적은 값은 저장해 다음에도 쓴다.
- 업로드 원본은 디스크에 저장하지 않는다. 확정하거나 취소할 때까지 세션(메모리)에만 둔다. 되돌리기는 ImportBatch 기준으로 한다.

### 7.1 표준 CSV 형식

첫 줄은 머리글이고 열 이름은 5.1의 필드 이름과 같다. 열 순서는 상관없다.

```csv
tradeDate,type,symbol,market,quantity,price,amount,fee,tax,fxRate,memo
2025-01-02,BUY,JNJ,US,10,50,500,1,0,1300,
2025-02-03,BUY,005930,KR,10,70000,700000,100,0,,
2025-03-04,DIVIDEND,JNJ,US,0,,10,0,1.5,1380,
```

| 열 | 규칙 |
| --- | --- |
| tradeDate, type, symbol, market, quantity, amount | 필수. 날짜는 `yyyy-MM-dd`, 배당처럼 수량이 없는 거래는 quantity에 0 |
| price | BUY, SELL은 필수. 나머지는 비우면 0 |
| fee, tax | 비우면 0 |
| fxRate | 국내 종목은 비우면 1. 미국 종목은 비우면 환율 표의 **거래일** 값을 쓰고, 그 날짜가 없으면 "알 수 없음"이다. TRANSFER_IN은 원래 매수 당시 환율이라 반드시 적는다 |
| currency | 비우면 시장의 통화 |
| memo | 선택 |

- 필수 열이 없거나 모르는 열이 있으면 파일 전체를 거부한다. 열 이름을 잘못 써서 수수료가 조용히 빠지는 일을 막는다.
- 행 하나를 해석하지 못하면 "알 수 없음"과 이유를 보여주고 나머지 행은 계속 읽는다. 확정해도 그 행은 저장하지 않는다.
- `1E+05` 같은 지수 표기는 자릿수를 잃은 값일 수 있어 받지 않는다.
- 환율 표에서 채운 값은 거래에 저장한다. 나중에 환율 표를 고쳐도 저장된 거래는 바뀌지 않는다. 수동 입력도 같다.
- 같은 날 거래는 행 순서대로 계산하므로 **먼저 일어난 거래를 위에** 적는다.
- 인코딩은 UTF-8이고, 아니면 CP949(한국어 엑셀)로 읽는다.

### 7.2 나무증권 거래내역 CSV

실제 내보내기 파일(UTF-8)로 확인한 형식이다. 국내와 해외 거래, 입출금이 한 파일에 섞여 있다.

| 적요코드한글약명 | 처리 |
| --- | --- |
| 코스피매수 | BUY (KR) |
| 외화증권매수 | BUY (US) |
| 외화배당금입금 | DIVIDEND (US) |
| 배당금 | DIVIDEND (KR) |
| 외화매수 | EXCHANGE. 거래금액이 원화, 정산금액이 달러 |
| 이체입금, 오픈뱅킹은행입금이체 | DEPOSIT |
| 예탁금이용료 | INTEREST |
| 외화예탁금이용료 | INTEREST. 이용료는 달러, 세금합계는 원화로 적혀 있다. 입금일 환율로 원화로 바꾸고(원 단위 반올림), 세금은 그대로 쓴다. 달러 금액은 `usd`에 남겨 예수금 계산에 쓴다. 환율이 없으면 채워 달라고 한다. sourceKey는 원화가 아니라 달러 금액으로 만든다. 달러 금액을 남기기 전에 저장한 행은 같은 파일을 다시 가져오면 `usd`를 채운다 |
| 외화배당주 | 건너뜀. 주식배당 기록이며 수량과 금액이 모두 0이다. 값이 있으면 알 수 없음 |
| 외화단수주매각대금 | DIVIDEND (US), 메모 "단수주 매각대금". 주식배당 중 1주가 안 되는 몫을 판 돈이며 수량은 들어오지 않는다 |
| 외화세금출금 | TAX_ADJUST (US), tax = 거래금액. 주식배당에 매긴 원천징수 |
| 외화제세금환급 | TAX_ADJUST (US), tax = −거래금액 |
| 그 밖 (매도, 코스닥 매수, 출금 등) | 알 수 없음. 실제 파일로 형식을 확인한 뒤 추가한다 |

- **월 주식배당 종목**: 같은 날 외화배당주(0)와 외화세금출금이 오고, 며칠 뒤 외화단수주매각대금이 온다. 따라서 세후 배당은 매각대금에서 세금을 뺀 값이다. 다만 앱에서는 세금이 TAX_ADJUST로 들어가 실현손익에서 빠지고, 배당 합계와 YoC는 세전으로 보인다.
- 가져오기 미리보기는 건너뛴 행을 "건너뜀"과 이유로 보여 주고 저장하지 않는다.

- **순서**: 최신 거래가 위에 있으므로 뒤집어서 저장한다.
- **종목**: 미국 종목은 ISIN으로 적혀 있다. 사용자가 적은 티커를 `isin_symbol` 표에 기억한다. 적은 티커가 없으면 NH 해외주식 종목마스터 파일(`m_gtsstock.mst`)에서 찾는다.
  - 파일은 사용자가 서버에 두고, 경로를 `LEDGER_INSTRUMENT_MASTER_PATH`로 알려 준다. compose의 기본값은 `/data/m_gtsstock.mst`다.
  - 형식은 CP949, 고정 164바이트 레코드다. 국가코드(95/3)가 `USA`인 레코드의 표준코드(113/12, ISIN)와 심벌(98/12)을 쓴다.
  - 파일이 없거나 깨졌으면 경고 로그만 남기고 지금처럼 티커를 묻는다. 파일의 수정 시각이 바뀌면 다시 읽는다.
  - 찾은 티커는 `isin_symbol`에 저장하지 않는다. sourceKey는 티커가 아니라 파일의 코드로 만들어, 티커를 고쳐도 중복을 알아본다.
- **매수 수수료**: 해외 매수는 수수료 열이 0이어도 정산금액에 수수료가 들어 있다. `정산금액 − 거래금액`을 `fee`로 쓴다.
- **배당 세금**: `거래금액 − 정산금액`을 `tax`로 쓴다. 해외 배당은 두 금액이 같고 세금 열도 0이다. 원천징수 뒤의 금액으로 보이며 세전 금액은 파일에 없으므로, 입금액을 `amount`에 넣고 `tax`는 0으로 둔다. 세후 배당과 손익은 맞지만 세금 합계는 알 수 없다.
- 수수료·세금 열에 값이 있는데 금액 차이와 다르면 "알 수 없음"으로 둔다.
- **매수 환율**: 거래 행에 환율이 없다. 7일 안에 환전(외화매수)한 기록이 있으면 가장 최근 환전의 `원화 ÷ 달러`를 쓰고 메모에 남긴다. 실제로 낸 원화가 원가가 된다. 없으면 환율 표의 거래일 값을 쓴다.
- **배당 환율**: 환율 표의 입금일 값만 쓴다.
- 이름과 예수금 열은 미리보기 표와 저장 대상에서 뺀다. 예수금 열은 예수금 대조(6장)에만 쓴다. 달러가 움직인 행은 원화 예수금 칸이 0이고 반대도 같으므로, 행 종류로 통화를 정해 그 통화가 움직인 마지막 행의 값을 쓴다.

## 8. 외부 연동 (2단계)

### 8.1 증권사 (F8)

```java
public interface BrokerClient {
    String name();
    List<Transaction> fetchTransactions(LocalDate from, LocalDate to);
    List<BrokerHolding> fetchHoldings();   // 잔고 대조(F10)용
}
```

- 1순위: **NH투자증권 namuh PLUG** (현재 사용 증권사). 계좌 보유자가 신청하는 Open API이고 해외주식을 지원한다고 안내되어 있다. 다만 REST인지, 과거 거래·배당 내역 조회를 지원하는지는 **아직 확인하지 않았다**. 구현 전에 공식 문서(서비스가 llms.txt, Python SDK, MCP를 제공한다고 안내)부터 읽고 가능 여부를 정한다.
- 거래내역 조회를 지원하지 않으면, 증권사 API는 **잔고 대조와 현재가 조회용**으로만 쓰고 거래내역은 파일로 받는다.

#### 8.1.1 namuh PLUG 조사 결과 (2026-12-15, 해외 일봉은 실제 키로 확인)

출처: GitHub `PLUG-OpenAPI`(nhplug-sdk, nhplug-mcp), `https://www.nhplug.com/llms.txt`, `https://www.nhplug.com/openapi-docs/gbstock/llms-full.txt`(2026-12-03 판).

- **방식**: REST(HTTP/JSON). 모든 호출이 `POST`이고 요청은 `Input_0`, 응답은 `Output_0`/`Output_1`과 `rsp_cd`·`rsp_msg`로 온다. 실시간은 WebSocket이며 이 앱은 쓰지 않는다.
- **주소**: 운영은 `https://api.nhplug.com:8443`, 모의투자는 `https://moapi.nhplug.com:8443`. 해외 시세는 운영에만 있다.
- **인증**: 포털(`www.nhplug.com`)에서 앱키와 앱시크릿을 신청한다. `POST /oauth2/token`(`grant_type=client_credentials`, `scope=oob`)으로 24시간짜리 Bearer 토큰을 받는다. **재발급하면 보안 알림이 가므로** 토큰을 저장해 두고 401일 때만 다시 받는다.
- **유량**: REST는 초당 5건까지.
- **미국 현재가**: 두 가지가 있다.
  - `POST /gbstock/quote/v1/period`(일봉) 요청: `iem_cd`(티커), `end_dt`, `count`, `gubun=3`(일), `maxavg=0`, `xtick=0001`, `today_cls=0`, `market_cls=1`(정규장).
  - 일봉 응답: `Output_1[]`(최신순)의 `trade_date`, `close_prc`. 거래소 코드는 받지 않는다. **8.2의 "전 영업일 종가" 방식과 맞으므로 이것을 쓴다.**
  - `POST /gbstock/quote/v1/current`: `trdprc`(현재가), `trade_date`, `marketperiod_cls`(장 구분)를 준다. 시각은 미국 동부 기준이다.
  - 실시간 호가·체결(WebSocket `RH`·`RC`)만 유료 시세 약정이 필요하다고 적혀 있다. REST 시세 요금은 문서에 없다.
- **잔고·거래**:
  - 잔고: `/gbstock/inquiry/v1/balance`.
  - 거래: `/gbstock/inquiry/v1/dailyTransaction`.
  - 손익: `/common/inquiry/v1/periodPnl`.
  - 배당 전용 API는 없다. `totalTransaction`에 배당이 들어 있는지는 모른다. 따라서 거래내역은 지금처럼 파일로 받고, 잔고 대조(F10)는 나중에 검토한다.
- **확인 못 한 것**:
  - API 이용약관과 개인 사용 제한.
  - 장이 닫혀 있을 때의 응답.
  - 신청 자격.
- **구현**: `PlugPriceSource`(PriceSource, Market US). 8.2.3 참고.
- 증권사를 바꾸면 BrokerClient 구현체만 추가한다 (한국투자증권 KIS, KB증권 Open API 등).

### 8.2 시세·환율 (F6, F7)

| 제공자 | 1단계 | 2단계 |
| --- | --- | --- |
| 현재가 | 화면에서 수동 입력 | 국내 주식 **구현됨**: 공공데이터포털 (8.2.2). 미국 **구현됨**: namuh PLUG 해외 일봉 (8.2.3) |
| 환율 | 수동 입력, 거래내역 파일의 환율 | **구현됨**: 한국은행 ECOS 일별 매매기준율 (8.2.1) |

- 1단계에서는 종목마다, 통화마다 **날짜가 가장 늦은 값**으로 평가한다. 오래된 값이어도 쓰고 기준일을 화면에 표시한다. 미래 날짜는 받지 않는다.
- 같은 날짜를 다시 입력하면 덮어쓴다.
- **스케줄러를 두지 않는다.** (2단계) 화면을 열 때 오늘 날짜의 시세·환율이 없으면 그때 조회하고, 화면의 "새로고침" 버튼으로도 갱신한다. 한 번 받은 값은 PriceQuote/FxRate에 저장해 **하루 동안 캐시**한다. 서버가 꺼져 있어도 놓치는 작업이 없다.
- 조회에 실패하면 마지막으로 저장된 값을 쓰고, 화면에 "기준: 날짜·시각"을 표시한다.
- 비공식 시세 API(웹 스크래핑 등)는 쓰지 않는다. 막히거나 약관 문제가 생기기 쉽다.

### 8.2.1 한국은행 ECOS 환율

- 통계표 `731Y001`(주요국 통화의 대원화환율), 일별, 항목 `0000001`(원/미국달러 매매기준율). 영업일 값만 있다.
- 인증키는 `ECOS_API_KEY` 환경변수 또는 프로젝트 루트 `.env`(Git 제외). 비어 있으면 자동 조회를 끄고 수동 입력만 쓴다.
- **지난 날짜**: 거래 입력이나 가져오기에서 환율 표에 없는 날짜를 찾으면 그날까지 10일 안의 가장 최근 영업일 값을 받아 **그 날짜로** 저장한다. 주말 입금 배당은 직전 금요일 값이 된다.
- **현재 환율**: 화면을 열 때 가장 최근 환율이 오늘 것이 아니면 빠진 날짜(처음에는 최근 14일)를 받아 저장한다. 오늘 값이 아직 없으면 한 시간에 한 번만 다시 묻는다.
- 직접 입력한 값이 있으면 묻지도 덮어쓰지도 않는다. 출처(`MANUAL`, `ECOS`)는 설정 화면에 보인다.
- 조회에 실패하면 경고 로그를 남기고 1분 동안 묻지 않는다. 저장된 값을 쓰고, 없으면 지금처럼 미리보기에서 직접 입력을 받는다.
- 인증키가 든 요청 주소는 예외 메시지와 로그에 넣지 않는다.

### 8.2.2 공공데이터포털 국내 주식 현재가

- 서비스 `GetStockSecuritiesInfoService_V2`, 오퍼레이션 `getStockPriceInfo_V2`, `srtnCd`(6자리 코드)로 가장 최근 1건의 종가(`clpr`)와 기준일(`basDt`)을 받는다. **전 영업일 종가**이고 실시간이 아니다.
- KRX 상장 주식만 있다. 국내 ETF·ETN은 다른 서비스(증권상품시세정보)라 지금은 직접 입력한다.
- 인증키는 `DATA_GO_KR_API_KEY`. 포털이 보여주는 키가 인코딩된 형태(`%2B` 등)여도 받고, 보낼 때 값 전체를 인코딩한다.
- 화면을 열 때 거래한 적 있는 국내 종목마다 3시간에 한 번 묻는다. 새로 가져온 종목은 바로 묻는다.
- 저장된 가격이 같은 날짜이거나 더 최근이면(직접 입력 포함) 저장하지 않는다.
- 실패하면 경고 로그를 남기고 1분 동안 묻지 않는다. 인증키는 예외 메시지와 로그에 넣지 않는다.

### 8.2.3 namuh PLUG 미국 주식 현재가

- 해외 일봉 `POST /gbstock/quote/v1/period`에서 최신순으로 받은 `Output_1`의 첫 종가(`close_prc`)와 날짜(`trade_date`)를 쓴다. 요청은 `end_dt`(뉴욕 기준 오늘), `count=5`, `gubun=3`(일), `market_cls=1`(정규장)이다.
- **전 영업일 종가**만 쓴다. 뉴욕 시각 16:30 전에는 오늘 일봉이 장중 값이므로 건너뛴다.
- 비밀값은 `NAMUH_PLUG_API_KEY`, `NAMUH_PLUG_APP_SECRET`이다. 둘 중 하나라도 비어 있으면 자동 조회를 끈다.
- 토큰 처리:
  - 토큰은 메모리에만 둔다. 만료 1분 전까지 다시 쓰고, 401이 오면 한 번만 다시 받는다.
  - 앱을 재시작하면 토큰을 새로 받는다. 이때 보안 알림이 한 번 간다.
- 실패 처리:
  - 초당 5건 한도를 넘거나(429) 다른 오류가 나면 경고 로그를 남기고 1분 동안 묻지 않는다. 이는 `AutoFillPrices` 규칙을 따른다.
  - 예외 메시지에는 HTTP 상태만 넣는다. 토큰 요청 주소에 앱키와 시크릿이 들어 있기 때문이다.
- 묻는 주기, 저장 규칙, 직접 입력 우선은 8.2.2와 같다.

## 9. 화면

| 화면 | 내용 |
| --- | --- |
| 대시보드 | 총평가액, 총손익, 수익률, 최근 12개월 배당 합계 (모두 원화) / 종목별 비중 도넛 / 국내·미국 비중 / 월별 배당 막대 / 시세·환율 기준 시각 |
| 보유 현황 | 종목별 표(원화): 수량, 평균단가, 현재가, 평가손익, 누적 배당, 실현손익, 총손익, 비중. 시장(국내/미국) 필터, 열 정렬(htmx). 미국 종목은 행을 펼치면(htmx) 달러 금액, 매수 당시 평균 환율, 환차손익 표시 |
| 배당 | 월별 막대(종목별 누적), 종목별 표, YoC |
| 입금·환전 | 누적 입금, 환전별 환율과 손익, 예탁금이용료 |
| 거래내역 | 필터(기간·종목·유형), 수정·삭제, 출처 표시 |
| 가져오기 | 파일 업로드 → 미리보기(신규/중복/알 수 없음 구분, 모자란 티커·환율 입력) → 확정. 최근 가져오기 되돌리기 |
| 설정 | 계좌 관리(추가·이름 변경), 시세·환율 입력, (2단계) 증권사 연동 키 상태(값은 표시 안 함) |

**내 자산 가리기**

은행 앱의 "내 자산 가리기"처럼 평소에는 샘플 데이터를 보여 준다.

- 앱을 켤 때 실제 DB 옆에 샘플 DB(`<이름>-demo.db`)를 새로 만든다. 같은 마이그레이션을 적용한 뒤 `db/demo/seed.sql`을 넣는다.
- 요청마다 세션을 보고 DB를 고른다. 설정의 "내 자산 보기"를 누른 세션만 30분 동안 실제 DB를 쓴다. 화면 위쪽에 어느 쪽인지와 끝나는 시각, "가리기"를 표시한다.
- 샘플을 보는 중에는 변경 요청(POST)을 막고 설정 화면으로 보낸다. 실제 자산을 샘플 DB에 잘못 넣지 않게 하려는 것이다.
- 샘플을 보는 중에는 시세와 환율을 외부에서 받지 않는다.
- 화면 요청이 아닌 스레드(앱 시작, 마이그레이션, 상태 확인)는 실제 DB를 쓴다.
- `LEDGER_HIDE_ASSETS=false`로 끌 수 있다. 테스트는 끄고, 가리기 테스트에서만 켠다.
- 옆 사람 눈을 피하려는 기능이지 접근 제어가 아니다. 같은 네트워크의 누구나 버튼을 누를 수 있다.

**공통 규칙**

- 모르는 값은 "—"로 표시하고 어느 종목의 시세가 없는지 알린다. 모든 보유 종목의 시세를 알면 비중을 평가액으로, 하나라도 모르면 투자 원가로 계산하고 기준을 화면에 적는다.
- 이익은 빨강, 손실은 파랑으로 쓰고 `+`, `-` 부호를 함께 붙인다.
- 차트 색은 순위가 아니라 종목에 붙인다. 투입원금이 큰 7종목까지 색을 주고 나머지는 "기타"로 묶는다.
- 원장이 모순되면(매수 없는 매도 등) 현황 화면 대신 문제가 된 거래와 수정 링크를 보여준다. 거래내역과 가져오기 화면은 계속 열린다.
- 되돌리기는 가져온 뒤 고친 거래도 함께 삭제한다.
- 업로드한 원본은 저장하지 않는다. 원본과 미리보기 결과는 확정하거나 취소할 때까지 세션(메모리)에만 둔다.
- htmx와 Chart.js는 외부 CDN 없이 앱이 직접 제공한다.

## 10. 보안·개인정보

- 증권사 API 키, 계좌번호는 **환경변수나 `.env`** 에만 둔다. 코드, 설정 파일, 배포 스크립트, Git에 넣지 않는다. `.env.example`만 커밋한다. `.gitignore`에 `.env`, `data/`(SQLite 파일), 업로드 원본 폴더를 넣는다.
- 증권사 API는 조회 권한만 신청하고, 주문 엔드포인트를 감싸는 코드는 만들지 않는다.
- **접근은 Tailscale과 LAN으로만 한다.** Tailscale Funnel이나 공유기 포트포워딩으로 공개하지 않는다. 로그인 기능이 없으므로 이것이 유일한 접근 통제다.
- 로그인이 없으므로 다른 웹사이트가 브라우저를 통해 거래를 바꾸지 못하게, 변경 요청의 `Origin`이 접속 주소와 다르면 거부한다. 리버스 프록시를 두면 `Host` 헤더를 그대로 넘겨야 한다.
- Tailscale ACL에서 이 포트를 열 기기를 정한다.
- 테스트 데이터는 가짜 값만 쓴다. 실제 거래내역 파일은 저장소에 넣지 않는다.
- 로그에 거래 금액·계좌번호를 남기지 않는다 (건수와 배치 ID만).

## 11. 배포·운영 (홈서버)

기존 홈서버(Docker, Tailscale)의 운영 규칙을 따른다.

| 항목 | 내용 |
| --- | --- |
| 이미지 | multi-stage Dockerfile: Gradle 빌드 단계 → `eclipse-temurin:21-jre` 실행 단계. GitHub Actions에서 빌드해 `ghcr.io/<user>/portfolio-ledger`(비공개)로 푸시 (11.1) |
| 실행 정의 | `server-config/ledger/docker-compose.ledger.yml` (프로젝트명 `ledger`). 아래 항목(포트, 마운트, 메모리 등)을 이 파일에 적는다 |
| 포트 | <HOST_PORT> (예정, 배포 전 사용 여부 확인). LAN과 Tailscale IP에 **둘 다** 바인딩: `-p <LAN_IP>:<HOST_PORT>:8080 -p <TAILSCALE_IP>:<HOST_PORT>:8080`. 한쪽만 바인딩하면 다른 경로가 막힌다 |
| 데이터 | `<DATA_DIR>/portfolio-ledger/` 바인드 마운트 → 컨테이너 `/data` (SQLite 파일, 업로드 임시 폴더). DB 경로는 `LEDGER_DB_PATH=/data/ledger.db`로 지정 |
| 접속 주소 | 앱은 기본으로 `127.0.0.1`에만 열린다. 컨테이너에서는 `SERVER_ADDRESS=0.0.0.0`을 지정하고, 외부 노출은 위 포트 바인딩으로 제한한다 |
| 비밀값 | `--env-file .env`. 배포 스크립트에 하드코딩하지 않는다 |
| 메모리 | `--memory 512m`, JVM은 `-XX:MaxRAMPercentage=75`. 서버의 다른 서비스와 메모리를 나눠 쓴다 |
| 타임존 | `TZ=Asia/Seoul` |
| 헬스체크 | Spring Actuator `/actuator/health`만 노출 |
| 실행 사용자 | root가 아닌 `.env`의 `LEDGER_UID:LEDGER_GID`. 데이터 폴더 소유자와 같아야 한다 |
| 백업 | 하지 않는다. DB를 잃으면 증권사 거래내역을 다시 가져온다. 환율은 자동으로 다시 받고, 직접 적은 티커, 현재가, 수동 입력 거래는 다시 넣는다 |
| 모니터링 | 상태 확인 주소를 모니터링 도구에 등록. 배포 결과는 ntfy로 알림 (11.1) |
| 재시작 | `restart: unless-stopped` |

### 11.1 CI/CD (GitHub Actions)

다른 프로젝트의 `deploy.yml`과 같은 구조를 쓴다. GitHub 러너에서 빌드하고, GHCR에 올린 뒤, 고정한 known_hosts로 SSH 접속해 배포한다. 다른 점은 두 가지다.

- **Tailscale 경유:** 홈서버를 인터넷에 직접 열지 않으려고, SSH 전에 `tailscale/github-action`으로 tailnet에 붙는다.
- **배포 파일 위치:** compose 파일과 `deploy.sh`는 앱 저장소가 아니라 **`server-config`** 에 둔다. 워크플로는 파일을 올리지 않고(scp 없음) 이미지 태그만 넘긴다. 홈서버의 다른 서비스와 같은 곳에서 관리하고 같은 방식으로 백업하기 위함이다.

```mermaid
flowchart LR
    PUSH["main에 push / PR"] --> TEST["test 잡<br>gradle test"]
    TEST -->|main만| BUILD["build-and-push 잡<br>GHCR push<br>태그: latest, sha-xxxxxxx"]
    BUILD --> DEPLOY["deploy 잡<br>시크릿 검사 → Tailscale 접속<br>→ SSH → deploy.sh sha-xxxxxxx"]
    DEPLOY --> SRV["홈서버 server-config/ledger/<br>pull → up -d → 헬스체크 → ntfy"]
```

**파일 배치**

| 저장소 | 경로 | 내용 |
| --- | --- | --- |
| portfolio-ledger | `.github/workflows/deploy.yml` | test → build-and-push → deploy |
| portfolio-ledger | `deploy/` | 아래 `ledger/` 파일의 원본과 설치 안내. 실제 값은 적지 않는다 |
| portfolio-ledger | `Dockerfile` | multi-stage (Gradle → `eclipse-temurin:21-jre`) |
| server-config | `ledger/docker-compose.ledger.yml` | 이미지 `ghcr.io/<user>/portfolio-ledger:${IMAGE_TAG}`, 포트·마운트·메모리 등 11장 표의 값 |
| server-config | `ledger/deploy.sh` | 서버에서 실행되는 배포 스크립트 (아래) |
| server-config | `ledger/.env` (gitignore), `ledger/.env.example` | 앱 비밀값, 마지막 배포 태그(`IMAGE_TAG`) |

**워크플로 (`.github/workflows/deploy.yml`) 골격**

```yaml
name: Test, build and deploy

on:
  push:
    branches: [main]
  pull_request:
  workflow_dispatch:
    inputs:
      tag:
        description: "배포할 이미지 태그 (예: sha-1a2b3c4). 롤백용. 비우면 빌드 후 새 태그 배포"
        required: false

jobs:
  test:
    if: github.event_name != 'workflow_dispatch' || inputs.tag == ''
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v6
      - uses: actions/setup-java@v5
        with: { distribution: temurin, java-version: '21', cache: gradle }
      - run: ./gradlew test

  build-and-push:
    needs: test
    if: github.ref == 'refs/heads/main' && github.event_name != 'pull_request'
    runs-on: ubuntu-latest
    permissions: { contents: read, packages: write }
    outputs:
      tag: ${{ steps.tag.outputs.tag }}
    steps:
      - uses: actions/checkout@v6
      - uses: docker/login-action@v4
        with: { registry: ghcr.io, username: '${{ github.actor }}', password: '${{ secrets.GITHUB_TOKEN }}' }
      - id: meta
        uses: docker/metadata-action@v6
        with:
          images: ghcr.io/${{ github.repository }}
          tags: |
            type=raw,value=latest
            type=sha
      - uses: docker/build-push-action@v7
        with:
          context: .
          platforms: linux/amd64
          push: true
          tags: ${{ steps.meta.outputs.tags }}
          labels: ${{ steps.meta.outputs.labels }}
      - id: tag
        run: echo "tag=sha-${GITHUB_SHA::7}" >> "$GITHUB_OUTPUT"

  deploy:
    needs: build-and-push
    # 롤백(workflow_dispatch + tag)일 때는 빌드를 건너뛰고 바로 배포
    if: always() && (needs.build-and-push.result == 'success' || (github.event_name == 'workflow_dispatch' && inputs.tag != ''))
    runs-on: ubuntu-latest
    environment: production
    permissions: { contents: read }
    env:
      DEPLOY_HOST: ${{ secrets.DEPLOY_HOST }}
      DEPLOY_USER: ${{ secrets.DEPLOY_USER }}
      DEPLOY_SSH_KEY: ${{ secrets.DEPLOY_SSH_KEY }}
      DEPLOY_KNOWN_HOSTS: ${{ secrets.DEPLOY_KNOWN_HOSTS }}
      TAG: ${{ inputs.tag || needs.build-and-push.outputs.tag }}
    steps:
      - name: Require deploy secrets
        run: |
          for name in DEPLOY_HOST DEPLOY_USER DEPLOY_SSH_KEY DEPLOY_KNOWN_HOSTS; do
            [ -n "${!name}" ] || { echo "::error::$name secret not set"; exit 1; }
          done
          [[ "$TAG" =~ ^sha-[0-9a-f]{7}$ ]] || { echo "::error::bad tag '$TAG'"; exit 1; }
          # 다른 프로젝트와 같은 known_hosts 형식 검사
          printf '%s\n' "$DEPLOY_KNOWN_HOSTS" | tr -d '\r' \
            | awk -v h="$DEPLOY_HOST" '$1 == h && $2 == "ssh-ed25519" { ok = 1 } END { exit !ok }' \
            || { echo "::error::DEPLOY_KNOWN_HOSTS has no '<DEPLOY_HOST> ssh-ed25519 ...' line"; exit 1; }

      - name: Connect to tailnet
        uses: tailscale/github-action@v3
        with:
          oauth-client-id: ${{ secrets.TS_OAUTH_CLIENT_ID }}
          oauth-secret: ${{ secrets.TS_OAUTH_SECRET }}
          tags: tag:ci

      - name: Deploy
        run: |
          install -m 700 -d ~/.ssh
          printf '%s\n' "$DEPLOY_SSH_KEY" | tr -d '\r' > ~/.ssh/deploy_key && chmod 600 ~/.ssh/deploy_key
          printf '%s\n' "$DEPLOY_KNOWN_HOSTS" | tr -d '\r' > ~/.ssh/known_hosts
          # 서버의 authorized_keys가 command=으로 deploy.sh만 허용한다. 태그는 SSH_ORIGINAL_COMMAND로 전달된다
          ssh -i ~/.ssh/deploy_key -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
            "$DEPLOY_USER@$DEPLOY_HOST" "$TAG"
```

- 위는 설계 때의 골격이다. 실제 파일은 `.github/workflows/deploy.yml`이고, 구현하며 바꾼 점은 아래와 같다.
  - 액션은 2026-12 기준 최신 메이저를 쓴다: checkout v7, setup-java v6, setup-buildx v4, login v4, metadata v6, build-push v7, tailscale v4, upload-artifact v7.
  - 이미지 이름은 `ghcr.io/yeunsuk/portfolio-ledger`로 고정한다. 저장소 이름에 대문자가 있어 `github.repository`를 쓰면 `deploy.sh`의 이름과 달라질 수 있다.
  - 태그는 `type=sha` 대신 직접 만든 `sha-${GITHUB_SHA::7}`을 쓴다. 배포 잡에 넘기는 값과 같은 문자열이 되게 한다.
  - 빌드는 GitHub Actions 캐시(`type=gha`)로 Gradle 의존성 단계를 재사용한다.
  - 테스트가 실패하면 테스트 보고서를 7일 동안 올린다.
  - deploy 잡은 `concurrency`로 한 번에 하나만 돈다. Tailscale OAuth 시크릿도 시작할 때 검사한다.
- 배포는 **`latest`가 아니라 `sha-xxxxxxx` 태그**로 한다. `workflow_dispatch`에 이전 태그를 넣어 실행하면 빌드 없이 그 버전으로 롤백된다.
- PR에서는 test 잡만 돈다.
- 서버가 꺼져 있을 때 배포가 실패하면 수동으로 다시 실행한다. 재시도 로직은 두지 않는다.

**서버 쪽 `server-config/ledger/deploy.sh`**

SSH 키의 `command=` 강제 명령으로 실행되며, 태그는 `$SSH_ORIGINAL_COMMAND`로 받는다.

1. 태그가 `^sha-[0-9a-f]{7}$`인지 검사. 아니면 즉시 종료
2. 이미지가 서버에 없으면 pull. 실패하면 실행 중인 앱과 `.env`는 그대로 둔다
3. `.env`의 `IMAGE_TAG`를 새 태그로 바꾸고 `docker compose up -d --wait`로 헬스체크가 통과할 때까지 최대 90초 대기. 실패하면 로그와 이전 태그를 출력하고 0이 아닌 코드로 끝낸다 ("완료"를 무조건 출력하지 않는다). 자동으로 롤백하지는 않는다
4. `docker image prune -f`
5. 결과(성공/실패, 태그)를 ntfy `<NTFY_TOPIC>` 토픽으로 알림

`.env`에 마지막 배포 태그가 남으므로, 서버에서 수동으로 `docker compose up -d`를 해도 같은 버전이 뜬다.

**비밀값과 권한**

| 위치 | 값 | 비고 |
| --- | --- | --- |
| GitHub Secrets | `DEPLOY_HOST` | `<TAILSCALE_IP>` (또는 MagicDNS 이름). known_hosts 첫 칸과 같아야 한다 |
| GitHub Secrets | `DEPLOY_USER` | `<deploy-user>` |
| GitHub Secrets | `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS` | 배포 전용 ed25519 키, `ssh-keyscan -t ed25519 <TAILSCALE_IP>` 결과 한 줄 |
| GitHub Secrets | `TS_OAUTH_CLIENT_ID`, `TS_OAUTH_SECRET` | Tailscale OAuth 클라이언트. 러너 노드에 `tag:ci`를 붙이고 임시(ephemeral) 노드로 접속 |
| 홈서버 | `docker login ghcr.io` (`read:packages`만 있는 PAT) | 비공개 이미지 pull용 |
| 홈서버 | `ledger/.env` | 앱 비밀값(증권사 키 등). **GitHub에는 올리지 않는다** |

- **Tailscale ACL:** `tag:ci`는 `<server>:22`에만 접근할 수 있게 제한한다. 기기별 ACL 작업과 같이 적용한다.
- **배포 전용 계정 `<deploy-user>`:** docker 그룹에 넣는다(사실상 root와 같은 권한이다). 그래서 `authorized_keys`에 `command="/home/<server-user>/server-config/ledger/deploy.sh",no-pty,no-port-forwarding,no-agent-forwarding,no-X11-forwarding`을 걸어 이 스크립트 외에는 실행할 수 없게 한다.
- 앱 이미지에는 비밀값을 넣지 않는다. 실행할 때 `.env`로만 주입한다.

**대안 (택하지 않음)**

- 홈서버에 self-hosted runner 두기: Tailscale·SSH 설정은 필요 없지만, 워크플로 코드가 서버에서 docker 권한으로 직접 실행되고 서버에서 빌드하면 느리다.
- 다른 프로젝트처럼 compose를 앱 저장소에 두고 scp로 올리기: 홈서버 서비스 설정이 저장소 두 곳으로 나뉘고, 배포 계정에 파일 쓰기 권한까지 줘야 해서 택하지 않았다.

## 12. 테스트 전략

- **코어 계산 테스트가 중심**이다. 손으로 계산한 예제(골든 케이스)를 테스트로 만든다: 매수 2회 후 일부 매도, 배당과 원천징수, 환율 변동, 액면분할, **국내·미국 종목이 섞인 포트폴리오의 원화 합계**, **미국 종목 일부 매도 시 원화 실현손익과 남은 `costKrw`**, 계좌가 둘일 때 계좌별 결과와 전체 합계.
- 저장소 테스트: BigDecimal이 TEXT로 정밀도 손실 없이 왕복되는지, Flyway 마이그레이션이 빈 DB에서 적용되는지.
- 임포터 테스트: 가짜 샘플 파일로 파싱, 중복 제거(겹치는 기간의 두 파일 포함), 알 수 없는 거래구분 처리, 종목코드 앞자리 0 복원.
- 어댑터는 인터페이스 뒤에 가짜 구현을 끼워 테스트한다. 실제 증권사 API를 호출하는 테스트는 기본 실행에서 빼고 수동 실행만.

## 13. 단계별 진행 계획

| 단계 | 작업 | 완료 기준 |
| --- | --- | --- |
| M1 | 프로젝트 생성, 코어 모델, PortfolioCalculator(`cost`·`costKrw` 이중 추적 포함), DividendAnalyzer | 골든 케이스 테스트 통과 |
| M2 | SQLite 저장(JdbcClient + Flyway, 금액 TEXT), 표준 CSV 가져오기, 중복 방지 | 같은 파일 두 번 올려도 거래 수 동일, BigDecimal 왕복 테스트 통과 |
| M3 | 웹 화면 (대시보드, 보유 현황, 배당, 거래내역) | 브라우저에서 수동 입력한 거래로 현황 확인 |
| M4 | 시세·환율 수동 입력, 원화 환산과 환차손익 | 국내·미국 혼합 포트폴리오가 원화로 합산되고, 미국 종목에 환차손익 표시 |
| M5 | 나무 거래내역 가져오기 (국내, 해외) | 실제 내보내기 파일 가져오기 성공, 계산한 보유 수량이 파일의 잔고와 일치 |
| M6 | Docker 이미지, 홈서버 배포 (11장) | 처음에는 수동 `deploy.sh`로 배포. LAN·Tailscale 양쪽에서 접속, 상태 모니터 등록 |
| M6.5 | CI/CD (11.1) | main에 push하면 테스트 → GHCR 푸시 → 홈서버 배포 → ntfy 알림까지 자동. 이전 sha로 `workflow_dispatch`를 실행해 롤백되는 것 확인 |
| M7 | namuh PLUG 조사 → BrokerClient 구현 또는 잔고 대조만 | 조사 결과를 이 문서 8.1에 기록 |

## 14. 결정 사항

| 항목 | 결정 | 반영 위치 |
| --- | --- | --- |
| 계좌 | 지금은 하나, 여러 계좌로 확장할 수 있게 설계 | 5.2 Account, 5.3 계좌 정책 |
| 대상 시장 | 국내주식과 미국주식 모두 | 6장 시장별 규칙, 7장 매핑 프로필 |
| 기본 통화 | 원화. 미국 종목은 달러 금액을 상세로 함께 표시 | 6장, 9장 |
| 저장소 이름 | `portfolio-ledger` | 문서 제목, 패키지명 |
| 데이터 접근 | JdbcClient + Flyway, JPA 미사용. 금액은 TEXT 저장 | 2장, 5.1 |
| 원가 추적 | 거래 통화 원가와 원화 원가를 함께 추적 | 6장 |
| 시세 갱신 | 스케줄러 없이 요청 시 갱신 + 하루 캐시 | 8.2 |
| 공개 범위 | Tailscale·LAN 전용, Funnel 미사용 | 10장, 11장 |
| CI/CD | 다른 프로젝트와 같은 구조(러너 빌드 → GHCR → SSH). Tailscale 경유, sha 태그 배포, 배포 파일은 `server-config` | 2장, 11.1 |
