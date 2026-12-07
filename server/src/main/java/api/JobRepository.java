package api;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JobRepository {
    private final JdbcTemplate db;

    public JobRepository(JdbcTemplate db) {
        this.db = db;
        db.execute("""
            CREATE TABLE IF NOT EXISTS jobs (
                id           TEXT PRIMARY KEY,
                file_name    TEXT NOT NULL,
                target_color TEXT NOT NULL,
                threshold    INTEGER NOT NULL,
                status       TEXT NOT NULL,
                created_at   TEXT DEFAULT CURRENT_TIMESTAMP
            )""");
        // Any job still marked 'processing' at startup was cut off by the last shutdown
        db.update("UPDATE jobs SET status = ? WHERE status = ?", JobStatus.ERROR.value(), JobStatus.PROCESSING.value());
    }

    public void create(String id, String fileName, String targetColor, int threshold) {
        db.update("INSERT INTO jobs (id, file_name, target_color, threshold, status) VALUES (?, ?, ?, ?, ?)",
                id, fileName, targetColor, threshold, JobStatus.PROCESSING.value());
    }

    public void updateStatus(String id, JobStatus status) {
        db.update("UPDATE jobs SET status = ? WHERE id = ?", status.value(), id);
    }

    public void delete(String id) {
        db.update("DELETE FROM jobs WHERE id = ?", id);
    }

    public JobStatus findStatus(String id) {
        List<String> rows = db.queryForList("SELECT status FROM jobs WHERE id = ?", String.class, id);
        return rows.isEmpty() ? null : JobStatus.fromValue(rows.get(0));
    }

    private static final String JOB_COLUMNS =
        "id, file_name AS fileName, target_color AS targetColor, threshold, status, created_at AS createdAt";

    // Returns the job as a map (turned into JSON by Spring), or null if no job has this id
    public Map<String, Object> findById(String id) {
        List<Map<String, Object>> rows = db.queryForList("SELECT " + JOB_COLUMNS + " FROM jobs WHERE id = ?", id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // All jobs, newest first
    public List<Map<String, Object>> findAll() {
        return db.queryForList("SELECT " + JOB_COLUMNS + " FROM jobs ORDER BY created_at DESC, rowid DESC");
    }
}
