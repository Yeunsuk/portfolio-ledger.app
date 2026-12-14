package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.CashFlowType;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.port.CashFlowRepository;
import com.yeunsuk.ledger.core.port.MarketQuotesProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class CashController {

    private final PortfolioReader reader;
    private final CashFlowRepository cashFlows;
    private final MarketQuotesProvider market;

    CashController(PortfolioReader reader, CashFlowRepository cashFlows, MarketQuotesProvider market) {
        this.reader = reader;
        this.cashFlows = cashFlows;
        this.market = market;
    }

    @GetMapping("/cash")
    String cash(Model model) {
        model.addAttribute("report", reader.cashReport());
        model.addAttribute("flows", cashFlows.findAll().reversed().stream()
                .filter(flow -> flow.type() != CashFlowType.EXCHANGE).toList());
        model.addAttribute("fxRate", market.current().fxRates().stream()
                .filter(rate -> rate.currency().equals(Market.US.currency())).findFirst().orElse(null));
        return "cash";
    }
}
