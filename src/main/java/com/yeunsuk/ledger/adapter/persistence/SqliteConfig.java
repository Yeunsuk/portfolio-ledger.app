package com.yeunsuk.ledger.adapter.persistence;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

@Configuration
class SqliteConfig {

    private static final int BUSY_TIMEOUT_MILLIS = 5_000;

    @Bean
    HikariDataSource dataSource(@Value("${ledger.db-path}") String dbPath) throws IOException {
        Path file = Path.of(dbPath).toAbsolutePath();
        Files.createDirectories(file.getParent()); // SQLite는 폴더를 만들어 주지 않는다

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
}
