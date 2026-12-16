package com.yeunsuk.ledger.web;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** 설정의 "내 자산 보기"와 "가리기". */
@Controller
@RequestMapping("/assets")
class AssetsController {

    private final HiddenAssets hiddenAssets;

    AssetsController(HiddenAssets hiddenAssets) {
        this.hiddenAssets = hiddenAssets;
    }

    @PostMapping("/show")
    String show(HttpSession session) {
        hiddenAssets.show(session);
        return "redirect:/";
    }

    @PostMapping("/hide")
    String hide(HttpSession session) {
        hiddenAssets.hide(session);
        return "redirect:/";
    }
}
