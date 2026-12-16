package com.yeunsuk.ledger.adapter.persistence;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * 실제 DB와 샘플 DB 두 개를 두고 요청마다 고른다 (설계서 9장 "내 자산 가리기").
 * 샘플 DB는 실제 DB 옆에 두고 앱을 켤 때마다 새로 만든다.
 */
@Configuration
class SqliteConfig {

    private static final int BUSY_TIMEOUT_MILLIS = 5_000;
    private static final String DEMO_SUFFIX = "-demo.db";

    @Bean
    DataSource dataSource(@Value("${ledger.db-path}") String dbPath) throws IOException {
        Path file = Path.of(dbPath).toAbsolutePath();
        Files.createDirectories(file.getParent()); // SQLite는 폴더를 만들어 주지 않는다
        // 테스트처럼 DB 파일이 여럿이어도 겹치지 않게 실제 파일 이름에 붙인다 (ledger.db → ledger-demo.db)
        String name = file.getFileName().toString().replaceFirst("\\.db$", "");
        return new LedgerDataSource(pool(file), demo(file.resolveSibling(name + DEMO_SUFFIX)));
    }

    private static HikariDataSource demo(Path file) throws IOException {
        for (String suffix : new String[] {"", "-wal", "-shm"}) {
            Files.deleteIfExists(Path.of(file + suffix));
        }
        HikariDataSource demo = pool(file);
        Flyway.configure().dataSource(demo).locations("classpath:db/migration").load().migrate();
        new ResourceDatabasePopulator(new ClassPathResource("db/demo/seed.sql")).execute(demo);
        return demo;
    }

    private static HikariDataSource pool(Path file) {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(BUSY_TIMEOUT_MILLIS);
        SQLiteDataSource sqlite = new SQLiteDataSource(config);
        sqlite.setUrl("jdbc:sqlite:" + file);

        HikariDataSource pool = new HikariDataSource();
        pool.setDataSource(sqlite);
        pool.setMaximumPoolSize(1); // SQLite는 한 번에 하나만 쓸 수 있다
        return pool;
    }

    /** DataView가 샘플이라고 하면 샘플 DB, 아니면 실제 DB. */
    static final class LedgerDataSource extends AbstractRoutingDataSource implements DisposableBean {

        private final HikariDataSource real;
        private final HikariDataSource demo;

        LedgerDataSource(HikariDataSource real, HikariDataSource demo) {
            this.real = real;
            this.demo = demo;
            setTargetDataSources(Map.of(false, real, true, demo));
            setDefaultTargetDataSource(real);
            afterPropertiesSet();
        }

        @Override
        protected Object determineCurrentLookupKey() {
            return DataView.isDemo();
        }

        @Override
        public void destroy() {
            demo.close();
            real.close();
        }
    }
}
