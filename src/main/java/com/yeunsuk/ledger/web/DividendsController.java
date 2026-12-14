package com.yeunsuk.ledger.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class DividendsController {

    private final PortfolioReader reader;

    DividendsController(PortfolioReader reader) {
        this.reader = reader;
    }

    @GetMapping("/dividends")
    String dividends(Model model) {
        PortfolioView view = reader.read();
        model.addAttribute("report", view.dividends());
        model.addAttribute("chart", new ChartData(view).dividendsByInstrument());
        return "dividends";
    }
}
