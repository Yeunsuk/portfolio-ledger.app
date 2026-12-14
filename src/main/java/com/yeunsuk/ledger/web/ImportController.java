package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.adapter.importer.ImportFormatException;
import com.yeunsuk.ledger.adapter.importer.ImportPreview;
import com.yeunsuk.ledger.adapter.importer.ImportResult;
import com.yeunsuk.ledger.adapter.importer.ImportRow.Status;
import com.yeunsuk.ledger.adapter.importer.ImportService;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 업로드 → 미리보기 → 확정. 원본 파일은 저장하지 않고, 읽은 결과만 확정하거나 취소할 때까지 세션에 둔다. */
@Controller
@RequestMapping("/import")
class ImportController {

    private static final String PENDING = "pendingImport";

    /** @param token 다른 탭에서 새 파일을 올린 뒤 예전 미리보기를 확정하는 일을 막는다 */
    private record Pending(String token, ImportPreview preview) {
    }

    private final ImportService imports;
    private final ImportBatchRepository batches;
    private final AccountRepository accounts;

    ImportController(ImportService imports, ImportBatchRepository batches, AccountRepository accounts) {
        this.imports = imports;
        this.batches = batches;
        this.accounts = accounts;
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
            ImportPreview preview = imports.preview(targetAccount, fileName(file), file.getBytes());
            session.setAttribute(PENDING, new Pending(UUID.randomUUID().toString(), preview));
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
        return "import-preview";
    }

    @PostMapping("/confirm")
    String confirm(@RequestParam String token, HttpSession session, RedirectAttributes redirect) {
        if (!(session.getAttribute(PENDING) instanceof Pending pending) || !pending.token().equals(token)) {
            redirect.addFlashAttribute("error", "미리보기가 만료되었습니다. 파일을 다시 올려 주세요.");
            return "redirect:/import";
        }
        ImportResult result = imports.confirm(pending.preview());
        session.removeAttribute(PENDING);
        redirect.addFlashAttribute("notice", "%d건을 저장했습니다. 중복 %d건, 알 수 없음 %d건은 저장하지 않았습니다."
                .formatted(result.saved(), result.duplicate(), result.unknown()));
        return "redirect:/import";
    }

    @PostMapping("/cancel")
    String cancel(HttpSession session) {
        session.removeAttribute(PENDING);
        return "redirect:/import";
    }

    @PostMapping("/{batchId}/undo")
    String undo(@PathVariable long batchId, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", "가져오기를 되돌려 거래 %d건을 삭제했습니다.".formatted(imports.undo(batchId)));
        return "redirect:/import";
    }

    /** 일부 브라우저가 붙이는 폴더 경로를 뗀다. */
    private static String fileName(MultipartFile file) {
        String name = file.getOriginalFilename();
        return name == null || name.isBlank() ? "이름 없는 파일" : name.substring(
                Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }
}
