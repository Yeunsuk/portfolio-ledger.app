package com.yeunsuk.ledger.web;

import com.yeunsuk.ledger.adapter.persistence.DataView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 은행 앱의 "내 자산 가리기"처럼 평소에는 샘플 데이터를 보여 준다 (설계서 9장).
 * 설정에서 "내 자산 보기"를 누르면 그 브라우저에서만 30분 동안 실제 자산을 보여 준다.
 * 옆 사람 눈을 피하려는 것이지 접근 제어가 아니다. 같은 네트워크의 누구나 버튼을 누를 수 있다.
 */
@Component
class HiddenAssets implements HandlerInterceptor, WebMvcConfigurer {

    static final Duration SHOW_FOR = Duration.ofMinutes(30);
    /** 템플릿에서 쓰는 요청 속성 이름 */
    static final String VIEW = "assetView";
    private static final String SHOWN_UNTIL = "assetsShownUntil";
    /** 샘플을 보는 중에도 되는 변경 요청. 보이기·가리기 자신이다 */
    private static final Set<String> ALWAYS_ALLOWED = Set.of("/assets/show", "/assets/hide");
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** @param shownUntil 실제 자산을 보여 주는 동안만 값이 있다 */
    record View(boolean demo, String shownUntil) {
    }

    private final boolean enabled;
    private final Clock clock;
    private final ZoneId zone;

    /** @param enabled false면 가리지 않고 늘 실제 자산을 보여 준다 (ledger.hide-assets) */
    @Autowired
    HiddenAssets(@Value("${ledger.hide-assets:true}") boolean enabled) {
        this(enabled, Clock.systemDefaultZone());
    }

    HiddenAssets(boolean enabled, Clock clock) {
        this.enabled = enabled;
        this.clock = clock;
        this.zone = clock.getZone();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!enabled) {
            DataView.useDemo(false);
            return true;
        }
        Instant until = shownUntil(request);
        boolean demo = until == null;
        DataView.useDemo(demo);
        request.setAttribute(VIEW, new View(demo, demo ? null : TIME.format(until.atZone(zone))));
        if (demo && !SAFE_METHODS.contains(request.getMethod())
                && !ALWAYS_ALLOWED.contains(request.getRequestURI().substring(request.getContextPath().length()))) {
            DataView.clear(); // 예외로 끝나면 afterCompletion이 불리지 않는다
            throw new AssetsHiddenException();
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception ex) {
        DataView.clear();
    }

    void show(HttpSession session) {
        session.setAttribute(SHOWN_UNTIL, clock.instant().plus(SHOW_FOR));
    }

    void hide(HttpSession session) {
        session.removeAttribute(SHOWN_UNTIL);
    }

    private Instant shownUntil(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(SHOWN_UNTIL) instanceof Instant until)) {
            return null;
        }
        if (!clock.instant().isBefore(until)) {
            session.removeAttribute(SHOWN_UNTIL);
            return null;
        }
        return until;
    }

    /** 샘플을 보는 중에 거래 입력이나 가져오기 같은 변경을 하려 했다. */
    static class AssetsHiddenException extends RuntimeException {

        AssetsHiddenException() {
            super("샘플 데이터를 보는 중에는 바꿀 수 없습니다. 설정에서 '내 자산 보기'를 누른 뒤 다시 해 주세요.");
        }
    }
}
