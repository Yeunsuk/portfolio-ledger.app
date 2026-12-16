package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.core.model.LedgerException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@ControllerAdvice
class WebExceptionHandler {

    /** 매수 내역 없이 매도만 있는 경우처럼 원장을 고쳐야 하는 상태. 어느 거래인지 알려준다. */
    @ExceptionHandler
    @ResponseStatus(HttpStatus.CONFLICT)
    String inconsistentLedger(LedgerException e, Model model) {
        model.addAttribute("problem", e.getMessage());
        model.addAttribute("transaction", e.transaction());
        return "ledger-problem";
    }

    /** 화면 위쪽에 샘플·실제 중 무엇을 보는지 보여 준다. HiddenAssets가 요청마다 정한다. */
    @ModelAttribute(HiddenAssets.VIEW)
    HiddenAssets.View assetView(HttpServletRequest request) {
        return (HiddenAssets.View) request.getAttribute(HiddenAssets.VIEW);
    }

    @ExceptionHandler
    String assetsHidden(HiddenAssets.AssetsHiddenException e, RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", e.getMessage());
        return "redirect:/settings";
    }

    @ExceptionHandler
    String tooLarge(MaxUploadSizeExceededException e, RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", "파일이 너무 큽니다. 5MB 이하만 올릴 수 있습니다.");
        return "redirect:/import";
    }
}
