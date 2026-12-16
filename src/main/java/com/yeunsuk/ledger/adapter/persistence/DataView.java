package com.yeunsuk.ledger.adapter.persistence;

/**
 * 지금 처리 중인 요청이 실제 자산 대신 샘플 데이터를 보는지. 화면 요청마다 웹 계층이 정하고 끝나면 지운다.
 * 정하지 않은 스레드(앱 시작, 마이그레이션)는 실제 DB를 쓴다.
 */
public final class DataView {

    private static final ThreadLocal<Boolean> DEMO = new ThreadLocal<>();

    private DataView() {
    }

    public static void useDemo(boolean demo) {
        DEMO.set(demo);
    }

    public static boolean isDemo() {
        return Boolean.TRUE.equals(DEMO.get());
    }

    public static void clear() {
        DEMO.remove();
    }
}
