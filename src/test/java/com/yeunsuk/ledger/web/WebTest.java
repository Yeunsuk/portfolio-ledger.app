package com.yeunsuk.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.port.AccountRepository;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WebTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private JdbcClient jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"/", "/holdings", "/dividends", "/transactions", "/transactions/new", "/import", "/settings", "/cash"})
    void 거래가_없어도_화면이_열린다(String path) throws Exception {
        assertThat(page(path)).contains("<main>").doesNotContain("th:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/app.css", "/app.js", "/webjars/htmx.org/dist/htmx.min.js",
            "/webjars/chart.js/dist/chart.umd.min.js"})
    void 화면이_쓰는_파일을_직접_제공한다(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    void 수동_입력한_거래가_시세_없이도_보유_현황에_나타난다() throws Exception {
        buyJnj();

        Transaction saved = transactions.findAll().getFirst();
        assertThat(saved.source()).isEqualTo(TransactionSource.MANUAL);
        // 원가 (500 + 1) × 1300 = 651,300원
        assertThat(page("/holdings")).contains("JNJ", "65,130원", "현재가나 환율이 없어", "—");
        assertThat(page("/")).contains("651,300원", "100.00%", "투자 원가 기준").doesNotContain("아직 거래가 없습니다");
        assertThat(page("/transactions")).contains("JNJ", "수동").doesNotContain("아직 거래가 없습니다");
    }

    @Test
    void 시세가_있으면_원화로_평가하고_달러_상세에_환차손익을_보여준다() throws Exception {
        buyJnj();
        savePrices("2025-03-01", "price.US.JNJ", "60");
        saveFx("2025-03-02", "1,400");

        // 평가액 840,000 − 원가 651,300 = 188,700
        assertThat(page("/")).contains("840,000원", "+188,700원", "28.97%", "평가액 기준",
                "시세 2025-03-01", "환율 1,400.00원 (2025-03-02)");
        assertThat(page("/holdings")).contains("84,000원", "+188,700원").doesNotContain("현재가나 환율이 없어");
        // 주가 손익 99 × 1400, 환차손익 501 × 100
        assertThat(page("/holdings/detail?accountId=1&market=US&symbol=JNJ"))
                .contains("$50.10", "1,300.00원", "+138,600원", "+50,100원");
    }

    @Test
    void 시장으로_거르고_없는_종목의_상세는_404다() throws Exception {
        buyJnj();

        assertThat(page("/holdings?market=KR&sort=TOTAL")).contains("표시할 종목이 없습니다");
        mvc.perform(get("/holdings/detail?accountId=1&market=US&symbol=SCHD")).andExpect(status().isNotFound());
    }

    @Test
    void 배당은_해당_없는_칸을_비우고_입력할_수_있다() throws Exception {
        mvc.perform(entry("DIVIDEND", "JNJ", "US").param("amount", "10").param("tax", "1.5").param("fxRate", "1380"))
                .andExpect(redirectedUrl("/transactions"));

        // 8.5 × 1380
        assertThat(page("/dividends")).contains("JNJ", "$8.50", "11,730원");
    }

    @Test
    void 잘못된_입력은_저장하지_않고_이유와_입력값을_보여준다() throws Exception {
        String body = mvc.perform(entry("BUY", "JNJ", "US").param("quantity", "열주").param("price", "50")
                        .param("amount", "500").param("fxRate", "1300"))
                .andExpect(status().isUnprocessableContent())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("수량(quantity) 값이 숫자가 아닙니다", "value=\"열주\"");
        assertThat(transactions.findAll()).isEmpty();
    }

    @Test
    void 수정해도_출처와_중복_방지_키는_그대로다() throws Exception {
        buyJnj();
        Transaction before = transactions.findAll().getFirst();
        assertThat(page("/transactions/" + before.id() + "/edit")).contains("value=\"1300\"");

        mvc.perform(post("/transactions/" + before.id()).param("tradeDate", "2025-01-02").param("type", "BUY")
                        .param("symbol", "JNJ").param("market", "US").param("quantity", "20").param("price", "50")
                        .param("amount", "1000").param("fxRate", "1300"))
                .andExpect(redirectedUrl("/transactions"));

        Transaction after = transactions.findAll().getFirst();
        assertThat(after.quantity()).isEqualByComparingTo("20");
        assertThat(after.sourceKey()).isEqualTo(before.sourceKey());
        assertThat(after.source()).isEqualTo(TransactionSource.MANUAL);
    }

    @Test
    void 거래를_삭제한다() throws Exception {
        buyJnj();
        long id = transactions.findAll().getFirst().id();

        mvc.perform(post("/transactions/" + id + "/delete")).andExpect(redirectedUrl("/transactions"));

        assertThat(transactions.findAll()).isEmpty();
        mvc.perform(post("/transactions/" + id + "/delete")).andExpect(status().isNotFound());
    }

    @Test
    void 거래내역을_기간과_종목과_유형으로_거른다() throws Exception {
        buyJnj();

        assertThat(page("/transactions?symbol=JNJ&type=BUY&from=2025-01-01&to=2025-01-02")).contains("1건 / 전체 1건");
        assertThat(page("/transactions?from=2025-01-03&to=&symbol=&type=")).contains("0건 / 전체 1건");
    }

    @Test
    void 매수_없는_매도는_어느_거래가_문제인지_알려준다() throws Exception {
        mvc.perform(entry("SELL", "5930", "KR").param("quantity", "1").param("price", "100").param("amount", "100"))
                .andExpect(redirectedUrl("/transactions"));

        String body = mvc.perform(get("/")).andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("005930", "/transactions/" + transactions.findAll().getFirst().id() + "/edit");
        assertThat(page("/transactions")).contains("005930"); // 고치러 갈 화면은 열려야 한다
    }

    @Test
    void 파일을_미리보기하고_확정하고_되돌린다() throws Exception {
        MockHttpSession session = new MockHttpSession();
        upload("""
                tradeDate,type,symbol,market,quantity,price,amount,fee,tax,fxRate
                2025-02-03,BUY,005930,KR,10,70000,700000,100,0,
                2025-02-04,BUY,<b>X</b>,US,1,10,10,0,0,
                """, session);
        String preview = mvc.perform(get("/import/preview").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(preview).contains("신규 1건 저장", "환율 표에도 2025-02-04 환율이 없습니다").doesNotContain("<b>X</b>");
        assertThat(transactions.findAll()).isEmpty();

        mvc.perform(post("/import/confirm").session(session).param("token", "예전 미리보기"));
        assertThat(transactions.findAll()).isEmpty();

        Matcher token = Pattern.compile("name=\"token\" value=\"([^\"]+)\"").matcher(preview);
        assertThat(token.find()).isTrue();
        mvc.perform(post("/import/confirm").session(session).param("token", token.group(1)))
                .andExpect(redirectedUrl("/import"));
        assertThat(transactions.findAll()).hasSize(1);

        Matcher undo = Pattern.compile("/import/\\d+/undo").matcher(page("/import"));
        assertThat(undo.find()).isTrue();
        mvc.perform(post(undo.group())).andExpect(redirectedUrl("/import"));
        assertThat(transactions.findAll()).isEmpty();
    }

    @Test
    void 나무_파일은_모자란_티커와_환율을_채워서_가져온다() throws Exception {
        MockHttpSession session = new MockHttpSession();
        upload("""
                거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,실거래일자
                20240314,가짜 ETF,US0000000010,0,0,4.25,4.25,0,0,,외화배당금입금,20240314
                20240304,,,0,0,700000,700000,0,0,홍길동,이체입금,20240304
                """, session);
        String before = preview(session);
        assertThat(before).contains("모자란 정보 채우기", "가짜 ETF 티커", "신규 1건", "입금").doesNotContain("홍길동");

        mvc.perform(post("/import/missing").session(session).param("token", token(before))
                .param("ticker.US0000000010", "fake").param("fx.2024-03-14", "천원"));
        assertThat(preview(session)).contains("모자란 정보 채우기"); // 하나라도 틀리면 저장하지 않는다

        mvc.perform(post("/import/missing").session(session).param("token", token(before))
                .param("ticker.US0000000010", "fake").param("fx.2024-03-14", "1,310"));
        String after = preview(session);
        assertThat(after).contains("신규 2건 저장", "FAKE").doesNotContain("모자란 정보 채우기");

        mvc.perform(post("/import/confirm").session(session).param("token", token(after)))
                .andExpect(redirectedUrl("/import"));
        assertThat(transactions.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.symbol()).isEqualTo("FAKE");
            assertThat(saved.fxRate()).isEqualByComparingTo("1310");
        });
    }

    @Test
    void 이용료는_총손익에_더하고_환전_손익은_따로_보여준다() throws Exception {
        MockHttpSession session = new MockHttpSession();
        upload("""
                거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,실거래일자
                20240415,,,0,0,300,260,0,40,,예탁금이용료,20240414
                20240305,가짜전자,000010,3,1000,3000,3010,10,0,,코스피매수,20240305
                20240304,,,0,0,130000,100,0,0,,외화매수,20240304
                20240304,,,0,0,700000,700000,0,0,,이체입금,20240304
                """, session);
        mvc.perform(post("/import/confirm").session(session).param("token", token(preview(session))));

        assertThat(page("/cash")).contains("700,000원", "260원", "1,300.00원", "현재 환율이 없어");
        saveFx("2025-03-01", "1450");
        savePrices("2025-03-01", "price.KR.000010", "1100");

        // 100달러 × 1,450 − 130,000
        assertThat(page("/cash")).contains("+15,000원");
        // 평가손익 3,300 − 3,010 + 이용료 260
        assertThat(page("/")).contains("+550원", "+15,000원").doesNotContain("+15,550원");

        upload("""
                거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,실거래일자
                20240304,,,0,0,700000,700000,0,0,,이체입금,20240304
                """, session);
        assertThat(preview(session)).contains("중복 1건");

        Matcher undo = Pattern.compile("/import/\\d+/undo").matcher(page("/import"));
        assertThat(undo.find()).isTrue();
        mvc.perform(post(undo.group()));
        assertThat(page("/cash")).contains("아직 기록이 없습니다");
    }

    @Test
    void 관리_기능은_상태_확인만_연다() throws Exception {
        assertThat(page("/actuator/health")).contains("\"status\":\"UP\"").doesNotContain("ledger.db");
        mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
    }

    private String preview(MockHttpSession session) throws Exception {
        return mvc.perform(get("/import/preview").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void 신규가_없어도_달러_이용료를_채울_수_있으면_저장할_수_있다() throws Exception {
        saveFx("2024-03-14", "1310");
        String csv = """
                거래일자,종목한글명,종목코드,거래수량,거래단가,거래금액,정산금액,거래후예수금,거래후잔고수량,이자금액,거래발생수수료,세금합계,상대고객성명,적요코드한글약명,의뢰인성명,거래후외화예수금,실거래일자
                20240314,,,0,0,0.31,0.31,0,0,0,0,60,,외화예탁금이용료,,0.31,20240314
                """;
        MockHttpSession session = new MockHttpSession();
        upload(csv, session);
        mvc.perform(post("/import/confirm").session(session).param("token", token(preview(session))));
        jdbc.sql("UPDATE cash_flow SET usd = '0'").update(); // 달러 금액을 저장하기 전 버전의 행

        upload(csv, session);
        String again = preview(session);
        assertThat(again).contains("신규 0건", "달러 이용료 1건 채우기", "일치").doesNotContain("disabled");
        mvc.perform(post("/import/confirm").session(session).param("token", token(again)))
                .andExpect(redirectedUrl("/import"));
        assertThat(jdbc.sql("SELECT usd FROM cash_flow").query(String.class).single()).isEqualTo("0.31");

        upload(csv, session);
        assertThat(preview(session)).contains("신규 0건 저장", "disabled"); // 채울 것이 없으면 다시 막힌다
    }

    private static String token(String preview) {
        Matcher token = Pattern.compile("name=\"token\" value=\"([^\"]+)\"").matcher(preview);
        assertThat(token.find()).isTrue();
        return token.group(1);
    }

    @Test
    void 형식이_다른_파일은_이유를_알려준다() throws Exception {
        mvc.perform(multipart("/import").file(file("아무 글\n")))
                .andExpect(redirectedUrl("/import"))
                .andExpect(result -> assertThat(result.getFlashMap().get("error")).isNotNull());
    }

    @Test
    void 다른_사이트에서_보낸_변경_요청은_거부한다() throws Exception {
        mvc.perform(entry("BUY", "JNJ", "US").header("Host", "localhost:8080").header("Origin", "http://evil.example"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/").header("Origin", "http://evil.example")).andExpect(status().isOk());
        mvc.perform(entry("DIVIDEND", "JNJ", "US").param("amount", "1").param("fxRate", "1300")
                        .header("Host", "localhost:8080").header("Origin", "http://localhost:8080"))
                .andExpect(redirectedUrl("/transactions"));
    }

    @Test
    void 국내와_미국_종목을_원화로_합산한다() throws Exception {
        buyJnj();
        mvc.perform(entry("BUY", "005930", "KR").param("quantity", "10").param("price", "70000")
                .param("amount", "700000"));
        savePrices("2025-03-01", "price.US.JNJ", "60", "price.KR.005930", "80,000");
        saveFx("2025-03-01", "1400");

        // 10 × 60 × 1400 + 10 × 80,000 = 1,640,000, 원가 651,300 + 700,000
        assertThat(page("/")).contains("1,640,000원", "+288,700원").doesNotContain("평가하지 못한");
    }

    @Test
    void 액면분할_전_현재가로는_평가하지_않는다() throws Exception {
        buyJnj();
        saveFx("2025-03-01", "1400");
        savePrices("2025-01-01", "price.US.JNJ", "60"); // 입력하는 거래일은 2025-01-02
        mvc.perform(entry("SPLIT", "JNJ", "US").param("quantity", "10").param("fxRate", "1300"))
                .andExpect(redirectedUrl("/transactions"));

        assertThat(page("/")).contains("평가하지 못한");
        savePrices("2025-01-03", "price.US.JNJ", "30");
        assertThat(page("/")).contains("840,000원").doesNotContain("평가하지 못한");
    }

    @Test
    void 잘못된_현재가가_있으면_하나도_저장하지_않는다() throws Exception {
        buyJnj();
        mvc.perform(entry("BUY", "005930", "KR").param("quantity", "1").param("price", "1").param("amount", "1"));

        String body = mvc.perform(post("/settings/prices").param("date", "2025-03-01")
                        .param("price.KR.005930", "70000").param("price.US.JNJ", "-1"))
                .andExpect(status().isUnprocessableContent())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("현재가는 0보다 커야 합니다", "value=\"70000\"");
        assertThat(page("/holdings")).contains("005930, JNJ");
    }

    @Test
    void 미래_날짜의_환율은_받지_않는다() throws Exception {
        mvc.perform(post("/settings/fx").param("fxDate", LocalDate.now().plusDays(2).toString()).param("rate", "1400"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void 거래에_환율을_비우면_환율_표의_거래일_값을_저장한다() throws Exception {
        mvc.perform(entry("DIVIDEND", "JNJ", "US").param("amount", "10")).andExpect(status().isUnprocessableContent());
        saveFx("2025-01-02", "1380");

        mvc.perform(entry("DIVIDEND", "JNJ", "US").param("amount", "10")).andExpect(redirectedUrl("/transactions"));

        assertThat(transactions.findAll().getFirst().fxRate()).isEqualByComparingTo("1380");
    }

    @Test
    void 계좌가_둘이면_계좌를_골라_입력할_수_있다() throws Exception {
        assertThat(page("/transactions/new")).doesNotContain("name=\"accountId\"");

        mvc.perform(post("/settings/accounts").param("broker", "KIS").param("type", "ISA").param("displayName", "내 ISA"))
                .andExpect(redirectedUrl("/settings"));

        long isa = accounts.findAll().getLast().id();
        assertThat(page("/transactions/new")).contains("name=\"accountId\"", "내 ISA");
        assertThat(page("/import")).contains("name=\"accountId\"");
        mvc.perform(entry("BUY", "005930", "KR").param("quantity", "1").param("price", "1").param("amount", "1")
                .param("accountId", String.valueOf(isa))).andExpect(redirectedUrl("/transactions"));
        assertThat(transactions.findAll().getFirst().accountId()).isEqualTo(isa);
        assertThat(page("/transactions?accountId=1")).contains("0건 / 전체 1건");
        assertThat(page("/holdings")).contains("내 ISA");
    }

    @Test
    void 원장이_모순되어도_설정_화면은_열린다() throws Exception {
        mvc.perform(entry("SELL", "005930", "KR").param("quantity", "1").param("price", "1").param("amount", "1"));

        assertThat(page("/settings")).contains("price.KR.005930");
    }

    private void savePrices(String date, String... fieldsAndValues) throws Exception {
        MockHttpServletRequestBuilder request = post("/settings/prices").param("date", date);
        for (int i = 0; i < fieldsAndValues.length; i += 2) {
            request.param(fieldsAndValues[i], fieldsAndValues[i + 1]);
        }
        mvc.perform(request).andExpect(redirectedUrl("/settings"));
    }

    private void saveFx(String date, String rate) throws Exception {
        mvc.perform(post("/settings/fx").param("fxDate", date).param("rate", rate))
                .andExpect(redirectedUrl("/settings"));
    }

    private void buyJnj() throws Exception {
        mvc.perform(entry("BUY", "jnj", "US").param("quantity", "10").param("price", "50").param("amount", "500")
                        .param("fee", "1").param("fxRate", "1,300"))
                .andExpect(redirectedUrl("/transactions"));
    }

    private static MockHttpServletRequestBuilder entry(String type, String symbol, String market) {
        return post("/transactions").param("tradeDate", "2025-01-02").param("type", type).param("symbol", symbol)
                .param("market", market);
    }

    private void upload(String csv, MockHttpSession session) throws Exception {
        mvc.perform(multipart("/import").file(file(csv)).session(session)).andExpect(redirectedUrl("/import/preview"));
    }

    private static MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "sample.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    private String page(String path) throws Exception {
        return mvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
