package com.yeunsuk.ledger.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class DashboardController {

    private final PortfolioReader reader;
    private final Formats formats;

    DashboardController(PortfolioReader reader, Formats formats) {
        this.reader = reader;
        this.formats = formats;
    }

    @GetMapping("/")
    String dashboard(Model model) {
        PortfolioView view = reader.read();
        ChartData charts = new ChartData(view);
        model.addAttribute("empty", view.rows().isEmpty());
        model.addAttribute("total", view.portfolio().total());
        model.addAttribute("totalProfit", view.totalProfit());
        model.addAttribute("returnRate", view.returnRate());
        model.addAttribute("cash", view.cash());
        model.addAttribute("dividends", view.dividends());
        model.addAttribute("unpriced", view.unpricedSymbols());
        model.addAttribute("priceAsOf", view.priceAsOf().orElse(null));
        model.addAttribute("fxRates", view.fxRatesInUse());
        model.addAttribute("byMarketValue", view.weighsByMarketValue());
        model.addAttribute("shares", view.sharesByInstrument());
        model.addAttribute("marketShares", view.sharesByMarket(formats));
        model.addAttribute("allocationChart", charts.allocation());
        model.addAttribute("dividendChart", charts.recentDividends());
        return "dashboard";
    }
}
