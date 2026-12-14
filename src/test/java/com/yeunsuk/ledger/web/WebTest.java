package com.yeunsuk.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yeunsuk.ledger.core.model.InstrumentKey;
import com.yeunsuk.ledger.core.model.Market;
import com.yeunsuk.ledger.core.model.MarketSnapshot;
import com.yeunsuk.ledger.core.model.Transaction;
import com.yeunsuk.ledger.core.model.TransactionSource;
import com.yeunsuk.ledger.core.port.MarketSnapshotProvider;
import com.yeunsuk.ledger.core.port.TransactionRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WebTest {

    private static final MarketSnapshot NO_PRICES = new MarketSnapshot(Map.of(), Map.of());

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TransactionRepository transactions;
    @MockitoBean
    private MarketSnapshotProvider market;

    @BeforeEach
    void 시세_없음() {
        given(market.current()).willReturn(NO_PRICES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/holdings", "/dividends", "/transactions", "/transactions/new", "/import"})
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
        given(market.current()).willReturn(new MarketSnapshot(
                Map.of(new InstrumentKey(Market.US, "JNJ"), new BigDecimal("60")),
                Map.of("USD", new BigDecimal("1400"))));
        buyJnj();

        // 평가액 840,000 − 원가 651,300 = 188,700
        assertThat(page("/")).contains("840,000원", "+188,700원", "28.97%", "평가액 기준");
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
        assertThat(preview).contains("신규 1건 저장", "환율(fxRate) 값이 없습니다").doesNotContain("<b>X</b>");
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
