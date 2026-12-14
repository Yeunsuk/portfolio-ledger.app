package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Money;
import com.yeunsuk.ledger.web.PortfolioView.Row;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
class HoldingsController {

    /** 정렬할 수 있는 열. 이름순만 오름차순이고 금액은 큰 순서다. 모르는 값은 맨 아래에 둔다. */
    enum Sort {
        SYMBOL(row -> Optional.empty()),
        WEIGHT(Row::weight),
        UNREALIZED(row -> row.position().krw().unrealized().map(Money::amount)),
        DIVIDEND(row -> Optional.of(row.position().krw().netDividend().amount())),
        REALIZED(row -> Optional.of(row.position().krw().realized().amount())),
        TOTAL(row -> row.position().krw().totalProfit().map(Money::amount));

        private final Comparator<Row> order;

        Sort(Function<Row, Optional<BigDecimal>> value) {
            this.order = Comparator.<Row, BigDecimal>comparing(row -> value.apply(row).orElse(null),
                            Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(row -> row.instrument().symbol());
        }
    }

    private final PortfolioReader reader;

    HoldingsController(PortfolioReader reader) {
        this.reader = reader;
    }

    @GetMapping("/holdings")
    String holdings(@RequestParam(required = false) Market market,
            @RequestParam(defaultValue = "WEIGHT") Sort sort, Model model) {
        PortfolioView view = reader.read();
        List<Row> rows = view.rows().stream()
                .filter(row -> market == null || row.instrument().market() == market)
                .sorted(sort.order)
                .toList();
        model.addAttribute("rows", rows);
        model.addAttribute("market", market);
        model.addAttribute("sort", sort.name());
        model.addAttribute("unpriced", view.unpricedSymbols());
        model.addAttribute("priceAsOf", view.priceAsOf().orElse(null));
        model.addAttribute("fxRates", view.fxRatesInUse());
        model.addAttribute("byMarketValue", view.weighsByMarketValue());
        model.addAttribute("showAccount", view.portfolio().accounts().size() > 1);
        return "holdings";
    }

    /** 미국 종목의 달러 상세. htmx가 행 아래에 끼워 넣는다. */
    @GetMapping("/holdings/detail")
    String detail(@RequestParam long accountId, @RequestParam Market market, @RequestParam String symbol,
            Model model) {
        PortfolioView view = reader.read();
        Row row = view.row(accountId, market, symbol)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("position", row.position());
        model.addAttribute("unrealizedBreakdown", row.position().unrealizedBreakdown().orElse(null));
        model.addAttribute("dividendYield",
                view.dividendOf(row.instrument()).flatMap(dividend -> dividend.yieldOnCost()));
        return "holding-detail";
    }
}
