package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.adapter.importer.ImportFormatException;
import com.yeunsuk.ledger.adapter.importer.ImportPreview;
import com.yeunsuk.ledger.adapter.importer.ImportResult;
import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.adapter.importer.ImportService;
import com.yeunsuk.ledger.adapter.input.InputText;
import com.yeunsuk.ledger.adapter.input.MissingInfo;
import com.yeunsuk.ledger.core.model.FxRate;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.QuoteSource;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.FxRateRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import com.yeunsuk.ledger.core.port.IsinSymbolRepository;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 업로드 → 미리보기 → 확정. 원본은 디스크에 저장하지 않고, 확정하거나 취소할 때까지 세션(메모리)에만 둔다. */
@Controller
@RequestMapping("/import")
class ImportController {

    private static final String PENDING = "pendingImport";

    private static final String TICKER_PREFIX = "ticker.";
    private static final String FX_PREFIX = "fx.";
    private static final Pattern TICKER = Pattern.compile("[A-Z][A-Z0-9.-]{0,9}");

    /**
     * @param token   다른 탭에서 새 파일을 올린 뒤 예전 미리보기를 확정하는 일을 막는다
     * @param content 모자란 정보를 채운 뒤 다시 읽을 원본
     */
    private record Pending(String token, ImportPreview preview, byte[] content) {
    }

    private final ImportService imports;
    private final ImportBatchRepository batches;
    private final AccountRepository accounts;
    private final IsinSymbolRepository symbols;
    private final FxRateRepository fxRates;

    ImportController(ImportService imports, ImportBatchRepository batches, AccountRepository accounts,
            IsinSymbolRepository symbols, FxRateRepository fxRates) {
        this.imports = imports;
        this.batches = batches;
        this.accounts = accounts;
        this.symbols = symbols;
        this.fxRates = fxRates;
    }

    @GetMapping
    String page(Model model) {
        model.addAttribute("batches", batches.findAll());
        model.addAttribute("accounts", accounts.findAll());
        model.addAttribute("accountId", accounts.getDefault().id());
        return "import";
    }

    @PostMapping
    String upload(@RequestParam MultipartFile file, @RequestParam(required = false) Long accountId,
            HttpSession session, RedirectAttributes redirect) throws IOException {
        if (file.isEmpty()) {
            redirect.addFlashAttribute("error", "파일을 선택해 주세요.");
            return "redirect:/import";
        }
        try {
            long targetAccount = accountId == null ? accounts.getDefault().id() : accountId;
            byte[] content = file.getBytes();
            ImportPreview preview = imports.preview(targetAccount, fileName(file), content);
            session.setAttribute(PENDING, new Pending(UUID.randomUUID().toString(), preview, content));
        } catch (ImportFormatException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/import";
        }
        return "redirect:/import/preview";
    }

    @GetMapping("/preview")
    String preview(HttpSession session, Model model) {
        if (!(session.getAttribute(PENDING) instanceof Pending pending)) {
            return "redirect:/import";
        }
        model.addAttribute("token", pending.token());
        model.addAttribute("preview", pending.preview());
        model.addAttribute("newCount", pending.preview().count(Status.NEW));
        model.addAttribute("duplicateCount", pending.preview().count(Status.DUPLICATE));
        model.addAttribute("unknownCount", pending.preview().count(Status.UNKNOWN));
        model.addAttribute("skippedCount", pending.preview().count(Status.SKIPPED));
        model.addAttribute("repairCount", imports.repairCount(pending.preview()));
        model.addAttribute("balanceChecks", imports.balanceChecks(pending.preview()));
        List<MissingInfo> missing = pending.preview().missing();
        model.addAttribute("missingTickers", missing.stream().filter(MissingInfo.Ticker.class::isInstance).toList());
        model.addAttribute("missingFxRates", missing.stream().filter(MissingInfo.FxRate.class::isInstance).toList());
        return "import-preview";
    }

    /** 티커와 환율을 저장하고 같은 파일을 다시 읽는다. 비워 둔 칸은 건너뛴다. */
    @PostMapping("/missing")
    String fillMissing(@RequestParam Map<String, String> form, HttpSession session, RedirectAttributes redirect) {
        if (!(session.getAttribute(PENDING) instanceof Pending pending)
                || !pending.token().equals(form.get("token"))) {
            return expired(redirect);
        }
        Map<String, String> tickers = new LinkedHashMap<>();
        List<FxRate> rates = new ArrayList<>();
        try {
            for (MissingInfo missing : pending.preview().missing()) {
                switch (missing) {
                    case MissingInfo.Ticker ticker -> filled(form, TICKER_PREFIX + ticker.isin())
                            .ifPresent(text -> tickers.put(ticker.isin(), ticker(text)));
                    case MissingInfo.FxRate rate -> filled(form, FX_PREFIX + rate.date())
                            .ifPresent(text -> rates.add(new FxRate(Market.US.currency(), rate.date(),
                                    InputText.number(rate.date() + " 환율", text), QuoteSource.MANUAL, Instant.now())));
                }
            }
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addFlashAttribute("form", form);
            return "redirect:/import/preview";
        }
        tickers.forEach(symbols::save);
        rates.forEach(fxRates::save);
        ImportPreview preview = imports.preview(
                pending.preview().accountId(), pending.preview().fileName(), pending.content());
        session.setAttribute(PENDING, new Pending(UUID.randomUUID().toString(), preview, pending.content()));
        return "redirect:/import/preview";
    }

    private static Optional<String> filled(Map<String, String> form, String field) {
        return Optional.ofNullable(form.get(field)).filter(text -> !text.isBlank());
    }

    private static String ticker(String text) {
        String ticker = text.strip().toUpperCase(Locale.ROOT);
        if (!TICKER.matcher(ticker).matches()) {
            throw new IllegalArgumentException("티커는 JNJ처럼 영문으로 적습니다: " + text);
        }
        return ticker;
    }

    private static String expired(RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", "미리보기가 만료되었습니다. 파일을 다시 올려 주세요.");
        return "redirect:/import";
    }

    @PostMapping("/confirm")
    String confirm(@RequestParam String token, HttpSession session, RedirectAttributes redirect) {
        if (!(session.getAttribute(PENDING) instanceof Pending pending) || !pending.token().equals(token)) {
            return expired(redirect);
        }
        ImportResult result = imports.confirm(pending.preview());
        session.removeAttribute(PENDING);
        String notice = "%d건을 저장했습니다. 중복 %d건, 알 수 없음 %d건은 저장하지 않았습니다."
                .formatted(result.saved(), result.duplicate(), result.unknown());
        long skipped = pending.preview().count(Status.SKIPPED);
        if (skipped > 0) {
            notice += " 저장할 것이 없는 %d건은 건너뛰었습니다.".formatted(skipped);
        }
        if (result.repaired() > 0) {
            notice += " 이미 있던 달러 예탁금이용료 %d건에 달러 금액을 채웠습니다.".formatted(result.repaired());
        }
        redirect.addFlashAttribute("notice", notice);
        return "redirect:/import";
    }

    @PostMapping("/cancel")
    String cancel(HttpSession session) {
        session.removeAttribute(PENDING);
        return "redirect:/import";
    }

    @PostMapping("/{batchId}/undo")
    String undo(@PathVariable long batchId, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", "가져오기를 되돌려 %d건을 삭제했습니다.".formatted(imports.undo(batchId)));
        return "redirect:/import";
    }

    /** 일부 브라우저가 붙이는 폴더 경로를 뗀다. */
    private static String fileName(MultipartFile file) {
        String name = file.getOriginalFilename();
        return name == null || name.isBlank() ? "이름 없는 파일" : name.substring(
                Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }
}
