package com.yeunsuk.ledger.adapter.persistence;

import com.yeunsuk.ledger.core.model.ImportBatch;
import com.yeunsuk.ledger.core.port.ImportBatchRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcImportBatchRepository implements ImportBatchRepository {

    private final JdbcClient jdbc;

    JdbcImportBatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long insert(ImportBatch batch) {
        return jdbc.sql("""
                        INSERT INTO import_batch (file_name, imported_at, transaction_count, mapping_profile)
                        VALUES (:fileName, :importedAt, :transactionCount, :mappingProfile)
                        RETURNING id
                        """)
                .param("fileName", batch.fileName())
                .param("importedAt", batch.importedAt().toString())
                .param("transactionCount", batch.transactionCount())
                .param("mappingProfile", batch.mappingProfile())
                .query(Long.class)
                .single();
    }

    @Override
    public List<ImportBatch> findAll() {
        return jdbc.sql("SELECT * FROM import_batch ORDER BY id DESC")
                .query((rs, rowNum) -> new ImportBatch(rs.getLong("id"), rs.getString("file_name"),
                        Instant.parse(rs.getString("imported_at")), rs.getInt("transaction_count"),
                        rs.getString("mapping_profile")))
                .list();
    }

    @Override
    public void delete(long id) {
        jdbc.sql("DELETE FROM import_batch WHERE id = :id").param("id", id).update();
    }
}
