package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.adapter.input.TransactionText;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.model.TransactionType;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/transactions")
class TransactionsController {

    private final TransactionRepository transactions;
    private final AccountRepository accounts;

    TransactionsController(TransactionRepository transactions, AccountRepository accounts) {
        this.transactions = transactions;
        this.accounts = accounts;
    }

    @GetMapping
    String list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "") String symbol,
            @RequestParam(required = false) TransactionType type, Model model) {
        List<Transaction> all = transactions.findAll();
        List<Transaction> found = all.stream()
                .filter(t -> from == null || !t.tradeDate().isBefore(from))
                .filter(t -> to == null || !t.tradeDate().isAfter(to))
                .filter(t -> symbol.isBlank() || t.symbol().equalsIgnoreCase(symbol.strip()))
                .filter(t -> type == null || t.type() == type)
                .toList()
                .reversed(); // 최근 거래부터
        model.addAttribute("transactions", found);
        model.addAttribute("totalCount", all.size());
        model.addAttribute("symbols", all.stream().map(Transaction::symbol).distinct().sorted().toList());
        model.addAttribute("types", TransactionType.values());
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("symbol", symbol);
        model.addAttribute("type", type);
        return "transactions";
    }

    @GetMapping("/new")
    String createForm(Model model) {
        TransactionText blank = new TransactionText(LocalDate.now().toString(), TransactionType.BUY.name(), "",
                Market.US.name(), "", "", "", "", "", "", "", "");
        return form(model, blank, null, null);
    }

    @PostMapping
    String create(@ModelAttribute("text") TransactionText text, Model model, HttpServletResponse response,
            RedirectAttributes redirect) {
        Transaction transaction;
        try {
            transaction = withZeros(text).toTransaction(0, accounts.getDefault().id(), TransactionSource.MANUAL,
                    UUID.randomUUID().toString());
        } catch (IllegalArgumentException e) {
            return rejected(model, response, text, null, e);
        }
        transactions.insertIfAbsent(transaction, null).orElseThrow();
        redirect.addFlashAttribute("notice", "거래를 추가했습니다: " + transaction.symbol());
        return "redirect:/transactions";
    }

    @GetMapping("/{id}/edit")
    String editForm(@PathVariable long id, Model model) {
        return form(model, TransactionText.of(find(id)), id, null);
    }

    @PostMapping("/{id}")
    String update(@PathVariable long id, @ModelAttribute("text") TransactionText text, Model model,
            HttpServletResponse response, RedirectAttributes redirect) {
        Transaction existing = find(id);
        Transaction changed;
        try {
            changed = withZeros(text).toTransaction(id, existing.accountId(), existing.source(), existing.sourceKey());
        } catch (IllegalArgumentException e) {
            return rejected(model, response, text, id, e);
        }
        transactions.update(changed);
        redirect.addFlashAttribute("notice", "거래를 수정했습니다: " + changed.symbol());
        return "redirect:/transactions";
    }

    @PostMapping("/{id}/delete")
    String delete(@PathVariable long id, RedirectAttributes redirect) {
        Transaction existing = find(id);
        transactions.delete(id);
        redirect.addFlashAttribute("notice", "거래를 삭제했습니다: " + existing.symbol());
        return "redirect:/transactions";
    }

    private Transaction find(long id) {
        return transactions.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 화면에서는 해당 없는 칸을 비워 둔다. 꼭 필요한 값이 빠졌는지는 거래 유형별 규칙이 0인지 보고 걸러낸다. */
    private static TransactionText withZeros(TransactionText text) {
        boolean trade = TransactionType.BUY.name().equals(text.type()) || TransactionType.SELL.name().equals(text.type());
        return trade ? text : new TransactionText(text.tradeDate(), text.type(), text.symbol(), text.market(),
                text.currency(), zeroIfBlank(text.quantity()), text.price(), zeroIfBlank(text.amount()), text.fee(),
                text.tax(), text.fxRate(), text.memo());
    }

    private static String zeroIfBlank(String value) {
        return value == null || value.isBlank() ? "0" : value;
    }

    private static String rejected(Model model, HttpServletResponse response, TransactionText text, Long id,
            IllegalArgumentException e) {
        response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
        return form(model, text, id, e.getMessage());
    }

    private static String form(Model model, TransactionText text, Long id, String error) {
        model.addAttribute("text", text);
        model.addAttribute("id", id);
        model.addAttribute("error", error);
        model.addAttribute("types", TransactionType.values());
        model.addAttribute("markets", Market.values());
        return "transaction-form";
    }
}
