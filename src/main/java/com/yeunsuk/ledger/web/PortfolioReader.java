package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.calc.CashBalanceCalculator;
import com.yeunsuk.ledger.core.calc.CashFlowAnalyzer;
import com.yeunsuk.ledger.core.calc.DividendAnalyzer;
import com.yeunsuk.ledger.core.calc.PortfolioCalculator;
import com.yeunsuk.ledger.core.model.CashBalance;
import com.yeunsuk.ledger.core.model.CashReport;
import com.yeunsuk.ledger.core.model.Holding;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.LedgerException;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.MarketQuotes;
import com.yeunsuk.ledger.core.model.Portfolio;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.CashFlowRepository;
import com.yeunsuk.ledger.core.port.MarketQuotesProvider;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** 원장을 읽어 화면에 필요한 계산 결과를 만든다. 결과는 저장하지 않고 요청마다 다시 계산한다. */
@Component
class PortfolioReader {

    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final CashFlowRepository cashFlows;
    private final MarketQuotesProvider market;
    private final CashFlowAnalyzer cashFlowAnalyzer = new CashFlowAnalyzer();
    private final CashBalanceCalculator balanceCalculator = new CashBalanceCalculator();
    private final PortfolioCalculator calculator = new PortfolioCalculator();
    private final DividendAnalyzer dividendAnalyzer = new DividendAnalyzer();

    PortfolioReader(AccountRepository accounts, TransactionRepository transactions, CashFlowRepository cashFlows,
            MarketQuotesProvider market) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.cashFlows = cashFlows;
        this.market = market;
    }

    PortfolioView read() {
        List<Transaction> ledger = transactions.findAll();
        MarketQuotes quotes = market.current().withoutPreSplitPrices(ledger);
        Portfolio portfolio = calculator.calculate(accounts.findAll(), ledger, quotes.snapshot());
        List<Holding> holdings = portfolio.accounts().stream()
                .flatMap(account -> account.positions().stream())
                .map(Position::holding)
                .toList();
        LocalDate today = LocalDate.now();
        return new PortfolioView(portfolio, dividendAnalyzer.analyze(ledger, holdings, today),
                cashReport(), quotes, today);
    }

    /** 오늘까지의 원장으로 계산한 모든 계좌의 예수금. */
    CashBalance cashBalance() {
        return balanceCalculator.balance(transactions.findAll(), cashFlows.findAll(), LocalDate.now());
    }

    Optional<BigDecimal> usdRate() {
        return market.current().snapshot().fxRateOf(Market.US.currency());
    }

    CashReport cashReport() {
        return cashFlowAnalyzer.analyze(
                cashFlows.findAll(), market.current().snapshot().fxRateOf(Market.US.currency()));
    }

    /** 현재가를 입력할 종목. 원장이 모순되어 보유분을 계산할 수 없으면 거래한 적이 있는 종목 전부. */
    List<InstrumentKey> instrumentsToPrice() {
        try {
            return read().heldInstruments();
        } catch (LedgerException e) {
            return transactions.findAll().stream().map(Transaction::instrument).distinct().sorted().toList();
        }
    }
}
