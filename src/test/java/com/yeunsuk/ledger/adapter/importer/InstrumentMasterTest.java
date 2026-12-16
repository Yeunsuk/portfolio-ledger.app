package com.yeunsuk.ledger.adapter.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 실제 m_gtsstock.mst와 레코드 구조만 같고 종목은 지어낸 값이다. */
class InstrumentMasterTest {

    private static final Charset CP949 = Charset.forName("MS949");

    @TempDir
    Path dir;

    @Test
    void 미국_종목만_ISIN으로_티커를_찾는다() {
        byte[] content = file(
                record("USA", "FAKE", "US0000000010", "가짜 배당 ETF"),
                record("USA", "FK.B", "US0000000028", "가짜 B주"),
                record("DEU", "XFAKE", "DE0000000010", "독일 가짜"));

        assertThat(InstrumentMaster.parse(content))
                .containsEntry("US0000000010", "FAKE")
                .containsEntry("US0000000028", "FK.B")
                .doesNotContainKey("DE0000000010");
    }

    @Test
    void 레코드_길이나_줄바꿈이_맞지_않으면_읽지_않는다() {
        byte[] content = file(record("USA", "FAKE", "US0000000010", "가짜"));
        assertThatThrownBy(() -> InstrumentMaster.parse(Arrays.copyOf(content, content.length - 1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("164");

        content[InstrumentMaster.RECORD_LENGTH - 1] = ' ';
        assertThatThrownBy(() -> InstrumentMaster.parse(content))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("줄바꿈");
    }

    @Test
    void 경로가_비었거나_파일이_없으면_찾지_않는다() {
        assertThat(new InstrumentMaster("").symbolOf("US0000000010")).isEmpty();
        assertThat(new InstrumentMaster(dir.resolve("none.mst").toString()).symbolOf("US0000000010")).isEmpty();
        // .env에 따옴표를 붙여 적은 경우. 앱이 뜨지 못하면 안 된다
        assertThat(new InstrumentMaster("\"C:Usersm_gtsstock.mst\"").symbolOf("US0000000010")).isEmpty();
    }

    @Test
    void 파일을_바꿔_넣으면_다시_읽는다() throws IOException {
        Path path = dir.resolve("m_gtsstock.mst");
        Files.write(path, file(record("USA", "OLD", "US0000000010", "가짜")));
        InstrumentMaster master = new InstrumentMaster(path.toString());
        assertThat(master.symbolOf("US0000000010")).hasValue("OLD");

        Files.write(path, file(record("USA", "NEW", "US0000000010", "가짜")));
        Files.setLastModifiedTime(path, FileTime.from(Instant.now().plusSeconds(60)));
        assertThat(master.symbolOf("US0000000010")).hasValue("NEW");

        Files.write(path, new byte[] {1, 2, 3}); // 깨진 파일
        Files.setLastModifiedTime(path, FileTime.from(Instant.now().plusSeconds(120)));
        assertThat(master.symbolOf("US0000000010")).isEmpty();
    }

    static byte[] file(byte[]... records) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] record : records) {
            out.writeBytes(record);
        }
        return out.toByteArray();
    }

    /** 레코드 구조는 m_gtsstock.h: 한글명 15/40, 국가 95/3, 심벌 98/12, 표준코드 113/12 */
    static byte[] record(String nation, String symbol, String isin, String korName) {
        byte[] record = new byte[InstrumentMaster.RECORD_LENGTH];
        Arrays.fill(record, (byte) ' ');
        put(record, 15, 40, korName);
        put(record, 95, 3, nation);
        put(record, 98, 12, symbol);
        put(record, 113, 12, isin);
        record[record.length - 1] = '\n';
        return record;
    }

    private static void put(byte[] record, int offset, int length, String value) {
        byte[] bytes = value.getBytes(CP949);
        System.arraycopy(bytes, 0, record, offset, Math.min(bytes.length, length));
    }
}
