package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.adapter.input.InputText;
import com.yeunsuk.ledger.adapter.price.AutoFillFxRates;
import com.yeunsuk.ledger.adapter.price.AutoFillPrices;
import com.yeunsuk.ledger.core.model.AccountType;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.PriceQuote;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.PriceQuoteRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 시세·환율 입력과 계좌 관리. */
@Controller
@RequestMapping("/settings")
class SettingsController {

    private static final String USD = Market.US.currency();
    private static final String PRICE_PREFIX = "price.";

    /** 현재가 입력 표의 한 줄. latest는 입력한 적이 없으면 null. */
    private record PriceRow(InstrumentKey instrument, PriceQuote latest) {

        /** 입력 칸 이름. 종목마다 다르다. */
        public String field() {
            return PRICE_PREFIX + instrument.market() + "." + instrument.symbol();
        }
    }

    private final PortfolioReader reader;
    private final PriceQuoteRepository prices;
    private final FxRateRepository fxRates;
    private final AccountRepository accounts;
    private final AutoFillFxRates autoFill;
    private final AutoFillPrices autoFillPrices;

    SettingsController(PortfolioReader reader, PriceQuoteRepository prices, FxRateRepository fxRates,
            AccountRepository accounts, AutoFillFxRates autoFill,
            AutoFillPrices autoFillPrices) {
        this.reader = reader;
        this.prices = prices;
        this.fxRates = fxRates;
        this.accounts = accounts;
        this.autoFill = autoFill;
        this.autoFillPrices = autoFillPrices;
    }

    @GetMapping
    String page(Model model) {
        return page(model, Map.of());
    }

    /** 비워 둔 종목은 건너뛴다. 하나라도 잘못되면 아무것도 저장하지 않는다. */
    @PostMapping("/prices")
    String savePrices(@RequestParam Map<String, String> form, Model model, HttpServletResponse response,
            RedirectAttributes redirect) {
        List<PriceQuote> quotes = new ArrayList<>();
        try {
            LocalDate date = quoteDate(form.get("date"));
            for (PriceRow row : priceRows()) {
                String text = form.get(row.field());
                if (text != null && !text.isBlank()) {
                    quotes.add(new PriceQuote(row.instrument(), date,
                            InputText.number(row.instrument().symbol() + " 현재가", text),
                            QuoteSource.MANUAL, Instant.now()));
                }
            }
        } catch (IllegalArgumentException e) {
            return rejected(model, response, form, e);
        }
        prices.saveAll(quotes);
        redirect.addFlashAttribute("notice", "현재가 %d건을 저장했습니다.".formatted(quotes.size()));
        return "redirect:/settings";
    }

    @PostMapping("/prices/delete")
    String deletePrice(@RequestParam Market market, @RequestParam String symbol, @RequestParam LocalDate date,
            RedirectAttributes redirect) {
        prices.delete(new InstrumentKey(market, symbol), date);
        redirect.addFlashAttribute("notice", "%s의 %s 현재가를 삭제했습니다.".formatted(symbol, date));
        return "redirect:/settings";
    }

    @PostMapping("/fx")
    String saveFxRate(@RequestParam Map<String, String> form, Model model, HttpServletResponse response,
            RedirectAttributes redirect) {
        FxRate rate;
        try {
            rate = new FxRate(USD, quoteDate(form.get("fxDate")), InputText.number("환율", form.get("rate")),
                    QuoteSource.MANUAL, Instant.now());
        } catch (IllegalArgumentException e) {
            return rejected(model, response, form, e);
        }
        fxRates.save(rate);
        redirect.addFlashAttribute("notice", rate.date() + " 환율을 저장했습니다.");
        return "redirect:/settings";
    }

    @PostMapping("/fx/delete")
    String deleteFxRate(@RequestParam LocalDate date, RedirectAttributes redirect) {
        fxRates.delete(USD, date);
        redirect.addFlashAttribute("notice", date + " 환율을 삭제했습니다.");
        return "redirect:/settings";
    }

    @PostMapping("/accounts")
    String addAccount(@RequestParam Map<String, String> form, @RequestParam AccountType type, Model model,
            HttpServletResponse response, RedirectAttributes redirect) {
        String name;
        try {
            name = InputText.required("계좌 이름", form.get("displayName"));
            accounts.add(InputText.required("증권사", form.get("broker")), type, name);
        } catch (IllegalArgumentException e) {
            return rejected(model, response, form, e);
        }
        redirect.addFlashAttribute("notice", "계좌를 추가했습니다: " + name);
        return "redirect:/settings";
    }

    @PostMapping("/accounts/{id}")
    String renameAccount(@PathVariable long id, @RequestParam String name, Model model, HttpServletResponse response,
            RedirectAttributes redirect) {
        try {
            accounts.rename(id, InputText.required("계좌 이름", name));
        } catch (IllegalArgumentException e) {
            return rejected(model, response, Map.of(), e);
        } catch (NoSuchElementException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
        }
        redirect.addFlashAttribute("notice", "계좌 이름을 바꿨습니다.");
        return "redirect:/settings";
    }

    /** 미래 날짜를 받으면 그날이 올 때까지 새로 입력한 값이 무시된다. */
    private static LocalDate quoteDate(String text) {
        LocalDate date = InputText.date("기준일", text);
        if (date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("기준일은 오늘보다 늦을 수 없습니다: " + date);
        }
        return date;
    }

    private List<PriceRow> priceRows() {
        Map<InstrumentKey, PriceQuote> latest = prices.findLatest().stream()
                .collect(Collectors.toMap(PriceQuote::instrument, Function.identity()));
        return reader.instrumentsToPrice().stream()
                .map(instrument -> new PriceRow(instrument, latest.get(instrument)))
                .toList();
    }

    private String rejected(Model model, HttpServletResponse response, Map<String, String> form,
            IllegalArgumentException e) {
        response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
        model.addAttribute("error", e.getMessage());
        return page(model, form);
    }

    /** @param form 거절된 입력. 다시 적지 않도록 칸에 채운다 */
    private String page(Model model, Map<String, String> form) {
        model.addAttribute("form", form);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("priceRows", priceRows());
        model.addAttribute("fxRates", fxRates.findAll());
        model.addAttribute("fxAutoFill", autoFill.enabled());
        model.addAttribute("krPriceAutoFill", autoFillPrices.supports(new InstrumentKey(Market.KR, "000000")));
        model.addAttribute("accounts", accounts.findAll());
        model.addAttribute("accountTypes", AccountType.values());
        return "settings";
    }
}
