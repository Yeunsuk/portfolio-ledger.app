package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.calc.DividendAnalyzer;
import com.yeunsuk.ledger.core.calc.PortfolioCalculator;
import com.yeunsuk.ledger.core.model.Holding;
import com.yeunsuk.ledger.core.model.Portfolio;
import com.yeunsuk.ledger.core.model.Position;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.MarketSnapshotProvider;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/** 원장을 읽어 화면에 필요한 계산 결과를 만든다. 결과는 저장하지 않고 요청마다 다시 계산한다. */
@Component
class PortfolioReader {

    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final MarketSnapshotProvider market;
    private final PortfolioCalculator calculator = new PortfolioCalculator();
    private final DividendAnalyzer dividendAnalyzer = new DividendAnalyzer();

    PortfolioReader(AccountRepository accounts, TransactionRepository transactions, MarketSnapshotProvider market) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.market = market;
    }

    PortfolioView read() {
        List<Transaction> ledger = transactions.findAll();
        Portfolio portfolio = calculator.calculate(accounts.findAll(), ledger, market.current());
        List<Holding> holdings = portfolio.accounts().stream()
                .flatMap(account -> account.positions().stream())
                .map(Position::holding)
                .toList();
        LocalDate today = LocalDate.now();
        return new PortfolioView(portfolio, dividendAnalyzer.analyze(ledger, holdings, today), today);
    }
}
