package com.yeunsuk.ledger.adapter.importer;

import com.yeunsuk.ledger.adapter.input.InputText;
import com.yeunsuk.ledger.adapter.input.MissingInfo;
import com.yeunsuk.ledger.adapter.input.MissingInfoException;
import com.yeunsuk.ledger.adapter.input.TransactionText;
import com.yeunsuk.ledger.core.model.CashFlow;
import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import com.yeunsuk.ledger.core.port.FxRateLookup;
import com.yeunsuk.ledger.core.port.IsinSymbolRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

/** 나무증권 거래내역 CSV를 읽는다 (DESIGN.md 7.2). 국내와 해외 거래가 한 파일에 섞여 있다. */
@Component
class NamuhCsvParser {

    static final String PROFILE = "namuh";

    private static final String DATE = "거래일자";
    private static final String ACTUAL_DATE = "실거래일자";
    private static final String KIND = "적요코드한글약명";
    private static final String NAME = "종목한글명";
    private static final String CODE = "종목코드";
    private static final String QUANTITY = "거래수량";
    private static final String PRICE = "거래단가";
    private static final String AMOUNT = "거래금액";
    private static final String SETTLED = "정산금액";
    private static final String FEE = "거래발생수수료";
    private static final String TAX = "세금합계";
    private static final String KRW_BALANCE = "거래후예수금";
    private static final String USD_BALANCE = "거래후외화예수금";

    private static final List<String> REQUIRED =
            List.of(DATE, ACTUAL_DATE, KIND, NAME, CODE, QUANTITY, PRICE, AMOUNT, SETTLED, FEE, TAX);
    /** 미리보기에 보여줄 열. 사람 이름과 예수금이 든 열은 넣지 않는다. */
    private static final List<String> SHOWN = List.of(DATE, KIND, NAME, CODE, QUANTITY, PRICE, AMOUNT, SETTLED);

    /**
     * @param taxSign 세금 출금·환급 행이면 거래금액을 tax에 넣을 부호(출금 1, 환급 -1). 나머지는 0
     * @param memo    거래에 남길 메모
     */
    private record Kind(TransactionType type, Market market, int taxSign, String memo) {

        Kind(TransactionType type, Market market) {
            this(type, market, 0, "");
        }
    }

    /** 실제 파일에서 확인한 거래 종류만 적는다. 나머지는 "알 수 없음"으로 보여준다. */
    private static final Map<String, Kind> TRADES = Map.of(
            "코스피매수", new Kind(TransactionType.BUY, Market.KR),
            "외화증권매수", new Kind(TransactionType.BUY, Market.US),
            "배당금", new Kind(TransactionType.DIVIDEND, Market.KR),
            "외화배당금입금", new Kind(TransactionType.DIVIDEND, Market.US),
            // 주식배당에서 1주가 안 되는 몫을 팔아 준 돈. 수량이 들어오지 않으므로 배당으로 본다
            "외화단수주매각대금", new Kind(TransactionType.DIVIDEND, Market.US, 0, "단수주 매각대금"),
            // 주식배당에 매긴 원천징수 세금과 그 환급
            "외화세금출금", new Kind(TransactionType.TAX_ADJUST, Market.US, 1, "세금 출금"),
            "외화제세금환급", new Kind(TransactionType.TAX_ADJUST, Market.US, -1, "세금 환급"));
    /** 거래도 현금 흐름도 아닌 행. 수량과 금액이 모두 0일 때만 건너뛴다 */
    private static final Map<String, String> SKIPPED = Map.of(
            "외화배당주", "주식배당 기록이며 수량과 금액이 없습니다. 1주가 안 되는 몫은 단수주 매각대금으로 들어옵니다");
    private static final Map<String, CashFlowType> CASH_FLOWS = Map.of(
            "이체입금", CashFlowType.DEPOSIT,
            "오픈뱅킹은행입금이체", CashFlowType.DEPOSIT,
            "외화매수", CashFlowType.EXCHANGE,
            "예탁금이용료", CashFlowType.INTEREST,
            "외화예탁금이용료", CashFlowType.INTEREST);
    private static final String USD_INTEREST = "외화예탁금이용료";

    private static final Pattern COMPACT_DATE = Pattern.compile("(\\d{4})(\\d{2})(\\d{2})");
    private static final Pattern US_ISIN = Pattern.compile("US[A-Z0-9]{9}\\d");
    private static final int EXCHANGE_VALID_DAYS = 7;

    private final FxRateLookup fxRates;
    private final IsinSymbolRepository symbols;
    private final InstrumentMaster master;

    NamuhCsvParser(FxRateLookup fxRates, IsinSymbolRepository symbols, InstrumentMaster master) {
        this.fxRates = fxRates;
        this.symbols = symbols;
        this.master = master;
    }

    static boolean accepts(CsvFile file) {
        return file.header().contains(KIND);
    }

    /**
     * 통화마다 그 통화가 움직인 마지막 행의 예수금. 달러가 움직인 행의 원화 예수금 칸은 늘 0이라
     * 행 종류로 어느 칸을 믿을지 정한다. 예수금 열이 없거나 모르는 종류뿐이면 빈 목록이다.
     */
    static List<StatedBalance> statedBalances(CsvFile file) {
        if (!file.header().contains(KRW_BALANCE) || !file.header().contains(USD_BALANCE)) {
            return List.of();
        }
        Map<String, StatedBalance> last = new LinkedHashMap<>();
        for (CSVRecord record : oldestFirst(file.records())) {
            if (!record.isConsistent()) {
                continue;
            }
            try {
                String kind = record.get(KIND);
                LocalDate date = date(record, DATE);
                if (movesKrw(kind)) {
                    last.put(Money.KRW, new StatedBalance(date, Money.KRW, number(record, KRW_BALANCE)));
                }
                if (movesUsd(kind)) {
                    String usd = Market.US.currency();
                    last.put(usd, new StatedBalance(date, usd, number(record, USD_BALANCE)));
                }
            } catch (IllegalArgumentException e) {
                // 읽지 못하는 행은 미리보기에서 "알 수 없음"으로 보여 준다. 대조에는 쓰지 않는다
            }
        }
        return List.copyOf(last.values());
    }

    private static boolean movesKrw(String kind) {
        Kind trade = TRADES.get(kind);
        return trade != null ? trade.market() == Market.KR
                : CASH_FLOWS.containsKey(kind) && !USD_INTEREST.equals(kind);
    }

    private static boolean movesUsd(String kind) {
        Kind trade = TRADES.get(kind);
        return trade != null ? trade.market() == Market.US
                : CASH_FLOWS.get(kind) == CashFlowType.EXCHANGE || USD_INTEREST.equals(kind);
    }

    /** @return 오래된 거래부터. 원장은 같은 날 거래를 저장한 순서대로 계산한다 */
    List<ImportRow> parse(long accountId, CsvFile file) {
        file.requireColumns(REQUIRED);
        SourceKeyGenerator sourceKeys = new SourceKeyGenerator();
        CashFlow lastExchange = null;
        List<ImportRow> rows = new ArrayList<>();
        for (CSVRecord record : oldestFirst(file.records())) {
            List<String> raw = record.isConsistent() ? SHOWN.stream().map(record::get).toList() : List.of();
            try {
                if (!record.isConsistent()) {
                    throw new IllegalArgumentException("열 개수가 머리글과 다릅니다");
                }
                String skipped = SKIPPED.get(record.get(KIND));
                if (skipped != null) {
                    rows.add(skip(record, skipped, raw));
                    continue;
                }
                CashFlowType cashFlowType = CASH_FLOWS.get(record.get(KIND));
                if (cashFlowType == null) {
                    rows.add(ImportRow.parsed(record.getRecordNumber(),
                            transaction(accountId, record, lastExchange, sourceKeys), raw));
                    continue;
                }
                CashFlow flow = USD_INTEREST.equals(record.get(KIND))
                        ? usdInterest(accountId, record) : cashFlow(accountId, record, cashFlowType);
                if (cashFlowType == CashFlowType.EXCHANGE) {
                    lastExchange = flow;
                }
                String sourceKey = USD_INTEREST.equals(record.get(KIND))
                        ? sourceKeys.nextUsdInterest(flow, number(record, AMOUNT)) : sourceKeys.next(flow);
                rows.add(ImportRow.parsed(record.getRecordNumber(), flow.withSourceKey(sourceKey), raw));
            } catch (IllegalArgumentException e) {
                rows.add(ImportRow.unknown(record.getRecordNumber(), e, raw));
            }
        }
        return rows;
    }

    private static ImportRow skip(CSVRecord record, String reason, List<String> raw) {
        if (number(record, QUANTITY).signum() != 0 || number(record, AMOUNT).signum() != 0
                || number(record, SETTLED).signum() != 0) {
            throw new IllegalArgumentException("수량이나 금액이 있는 " + record.get(KIND) + "은 아직 읽지 못합니다");
        }
        return ImportRow.skipped(record.getRecordNumber(), reason, raw);
    }

    /** 내보낸 파일은 최신 거래가 위에 있다. 사용자가 오래된 순으로 바꿔 저장한 파일은 그대로 읽는다. */
    private static List<CSVRecord> oldestFirst(List<CSVRecord> records) {
        boolean alreadyOldestFirst = !records.isEmpty() && records.getFirst().isConsistent()
                && records.getLast().isConsistent()
                && records.getFirst().get(DATE).compareTo(records.getLast().get(DATE)) < 0;
        return alreadyOldestFirst ? records : records.reversed();
    }

    private Transaction transaction(long accountId, CSVRecord record, CashFlow lastExchange,
            SourceKeyGenerator sourceKeys) {
        Kind kind = TRADES.get(record.get(KIND));
        if (kind == null) {
            throw new IllegalArgumentException("알 수 없는 거래 유형: " + record.get(KIND));
        }
        TransactionType type = kind.type();
        Market market = kind.market();
        LocalDate date = date(record, DATE);
        if (type == TransactionType.BUY && !date.equals(date(record, ACTUAL_DATE))) {
            throw new IllegalArgumentException("거래일자와 실거래일자가 다릅니다");
        }

        String code = record.get(CODE);
        Optional<CashFlow> exchange = type == TransactionType.BUY && market == Market.US
                ? usable(lastExchange, date) : Optional.empty();
        List<MissingInfo> missing = new ArrayList<>();
        String symbol = code;
        String fxRate = "";
        if (market == Market.US) {
            if (!US_ISIN.matcher(code).matches()) {
                throw new IllegalArgumentException("미국 종목의 ISIN이 아닙니다: " + code);
            }
            // 사용자가 적은 티커가 먼저다. 없으면 서버에 둔 종목마스터 파일에서 찾는다
            symbol = symbols.findSymbol(code).or(() -> master.symbolOf(code)).orElse(null);
            if (symbol == null) {
                missing.add(new MissingInfo.Ticker(code, record.get(NAME)));
            }
            Optional<BigDecimal> rate =
                    exchange.map(NamuhCsvParser::rate).or(() -> fxRates.rateOn(market.currency(), date));
            if (rate.isEmpty()) {
                missing.add(new MissingInfo.FxRate(date));
            }
            fxRate = rate.map(BigDecimal::toPlainString).orElse("");
        }
        if (!missing.isEmpty()) {
            throw new MissingInfoException(missing);
        }

        String memo = exchange.map(used -> used.date() + " 환전 환율").orElse(kind.memo());
        TransactionText text;
        if (kind.taxSign() != 0) {
            // 세금 출금·환급은 거래금액이 곧 세금이다
            BigDecimal tax = number(record, AMOUNT);
            if (tax.signum() <= 0 || tax.compareTo(number(record, SETTLED)) != 0) {
                throw new IllegalArgumentException("세금 행의 거래금액과 정산금액이 다릅니다");
            }
            text = new TransactionText(date.toString(), type.name(), symbol, market.name(), "", "0", "0", "0", "0",
                    tax.multiply(BigDecimal.valueOf(kind.taxSign())).toPlainString(), fxRate, memo);
        } else {
            BigDecimal deducted = deducted(record, type);
            boolean buy = type == TransactionType.BUY;
            text = new TransactionText(date.toString(), type.name(), symbol, market.name(), "",
                    record.get(QUANTITY), record.get(PRICE), record.get(AMOUNT),
                    buy ? deducted.toPlainString() : "0", buy ? "0" : deducted.toPlainString(), fxRate, memo);
        }
        Transaction transaction = text.toTransaction(0, accountId, TransactionSource.FILE, "", fxRates);
        // 티커를 고쳐 다시 올려도 같은 거래로 알아보도록 파일에 적힌 코드로 키를 만든다
        return transaction.withSourceKey(sourceKeys.next(transaction, code));
    }

    /**
     * 매수 수수료 또는 배당·이용료의 세금. 해외 매수는 수수료 열이 0이어도 정산금액에 수수료가 들어 있어
     * 거래금액과 정산금액의 차이로 구한다.
     */
    private static BigDecimal deducted(CSVRecord record, TransactionType type) {
        BigDecimal amount = number(record, AMOUNT);
        BigDecimal settled = number(record, SETTLED);
        BigDecimal deducted = type == TransactionType.BUY ? settled.subtract(amount) : amount.subtract(settled);
        BigDecimal written = number(record, FEE).add(number(record, TAX));
        if (deducted.signum() < 0 || written.signum() != 0 && written.compareTo(deducted) != 0) {
            throw new IllegalArgumentException("거래금액과 정산금액의 차이가 수수료·세금과 맞지 않습니다");
        }
        return deducted;
    }

    /** 환전 행은 거래금액이 원화, 정산금액이 달러다. */
    private static CashFlow cashFlow(long accountId, CSVRecord record, CashFlowType type) {
        BigDecimal amount = number(record, AMOUNT);
        BigDecimal tax = type == CashFlowType.INTEREST ? deducted(record, TransactionType.DIVIDEND) : BigDecimal.ZERO;
        BigDecimal usd = type == CashFlowType.EXCHANGE ? number(record, SETTLED) : BigDecimal.ZERO;
        if (type == CashFlowType.DEPOSIT && amount.compareTo(number(record, SETTLED)) != 0) {
            throw new IllegalArgumentException("입금의 거래금액과 정산금액이 다릅니다");
        }
        return new CashFlow(0, accountId, date(record, DATE), type, amount, tax, usd, "");
    }

    /**
     * 달러 예수금 이용료. 이용료는 달러로, 세금은 원화로 적혀 있다. 원화 현금 흐름이라 입금일 환율로 바꿔 저장한다.
     */
    private CashFlow usdInterest(long accountId, CSVRecord record) {
        LocalDate date = date(record, DATE);
        BigDecimal usd = number(record, AMOUNT);
        if (usd.compareTo(number(record, SETTLED)) != 0) {
            throw new IllegalArgumentException("외화 이용료의 거래금액과 정산금액이 다릅니다");
        }
        BigDecimal rate = fxRates.rateOn(Market.US.currency(), date)
                .orElseThrow(() -> new MissingInfoException(List.of(new MissingInfo.FxRate(date))));
        BigDecimal krw = usd.multiply(rate).setScale(0, RoundingMode.HALF_UP);
        return new CashFlow(0, accountId, date, CashFlowType.INTEREST, krw, number(record, TAX), usd, "");
    }

    /** 원 단위로 잘린 금액으로 나눈 값이라 소수 둘째 자리까지만 쓴다. */
    private static BigDecimal rate(CashFlow exchange) {
        return exchange.amountKrw().divide(exchange.usd(), 2, RoundingMode.HALF_UP);
    }

    private static Optional<CashFlow> usable(CashFlow exchange, LocalDate date) {
        return Optional.ofNullable(exchange)
                .filter(found -> !found.date().plusDays(EXCHANGE_VALID_DAYS).isBefore(date));
    }

    private static BigDecimal number(CSVRecord record, String column) {
        return InputText.number(column, record.get(column));
    }

    private static LocalDate date(CSVRecord record, String column) {
        return InputText.date(column, COMPACT_DATE.matcher(record.get(column)).replaceFirst("$1-$2-$3"));
    }
}
