package com.cassist.chapter;

import com.cassist.identity.Actor;
import com.cassist.problem.ProblemLibraryService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
class GenerationJobs {
    record Job(String id, String chapterId, String dimensionId, String libraryId, String language, ExerciseDifficulty difficulty, Actor actor) {}
    record Summary(String id, String status, String problemId, String message, String dimensionId, String libraryId,
                   String language, Instant createdAt, boolean inLibrary, String difficulty) {}

    private final JdbcTemplate jdbc;
    private final ProblemLibraryService libraries;

    GenerationJobs(JdbcTemplate jdbc, ProblemLibraryService libraries) {
        this.jdbc = jdbc;
        this.libraries = libraries;
    }

    List<Summary> list(String chapterId) {
        return jdbc.query("""
                SELECT id,status,problem_id,message,dimension_id,library_id,language,created_at,
                    EXISTS(SELECT 1 FROM library_problem lp WHERE lp.library_id=g.library_id AND lp.problem_id=g.problem_id) AS in_library, difficulty
                FROM chapter_generation g WHERE chapter_id=? ORDER BY created_at DESC,id DESC LIMIT 50
                """, (rs, n) -> new Summary(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getObject(8, LocalDateTime.class).toInstant(ZoneOffset.UTC), rs.getBoolean("in_library"), rs.getString("difficulty")), chapterId);
    }

    void enqueue(Job job) {
        jdbc.update("""
                INSERT INTO chapter_generation
                    (id,chapter_id,dimension_id,library_id,language,difficulty,owner_id,status,message,created_at,updated_at)
                VALUES (?,?,?,?,?,?,?,'QUEUED','待生成',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, job.id(), job.chapterId(), job.dimensionId(), job.libraryId(), job.language(), job.difficulty().name(), job.actor().id());
    }

    void progress(String id, String statusMessage, JsonNode candidate) {
        if (jdbc.update("""
                UPDATE chapter_generation SET status='RUNNING',message=?,candidate_json=?,updated_at=UTC_TIMESTAMP(6)
                WHERE id=? AND status IN ('QUEUED','RUNNING')
                """, statusMessage, candidate == null ? null : candidate.toString(), id) != 1)
            throw new IllegalStateException("GENERATION_INTERRUPTED");
    }

    private static final String LIBRARY_VERSIONS = """
            FROM library_problem lp JOIN problem_version v ON v.id=(
                SELECT pv.id FROM problem_version pv WHERE pv.problem_id=lp.problem_id
                ORDER BY pv.version_number DESC LIMIT 1)
            WHERE lp.library_id=?
            """;

    List<QuestionOutline> recent(Job job) {
        return jdbc.query("SELECT v.title,v.statement " + LIBRARY_VERSIONS + """
                ORDER BY EXISTS(SELECT 1 FROM chapter_problem cp WHERE cp.problem_version_id=v.id AND cp.dimension_id=?) DESC,
                    lp.position DESC, lp.problem_id LIMIT 16
                """, (rs, n) -> new QuestionOutline(rs.getString(1),rs.getString(2)), job.libraryId(), job.dimensionId());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public boolean completeIfNew(Job job, ExerciseCandidate candidate) {
        var current = jdbc.queryForObject("SELECT status FROM chapter_generation WHERE id=? FOR UPDATE", String.class, job.id());
        if (!"RUNNING".equals(current)) throw new IllegalStateException("GENERATION_INTERRUPTED");
        libraries.lockForWrite(job.actor(),job.libraryId());
        var draft = candidate.draft();
        var proposed = new QuestionOutline(draft.title(),draft.statement());
        // Recheck all current members after acquiring the shared library write lock.
        boolean duplicate = jdbc.query("""
                SELECT v.title,v.statement,
                    (v.problem_type='PROGRAM' AND BINARY TRIM(v.reference_answer)=BINARY TRIM(?))
                """ + LIBRARY_VERSIONS, (ResultSetExtractor<Boolean>) rs -> {
            while (rs.next()) {
                if (rs.getBoolean(3) || proposed.repeats(new QuestionOutline(rs.getString(1),rs.getString(2)))) return true;
            }
            return false;
        }, draft.referenceAnswer(), job.libraryId());
        if (duplicate) return false;
        var saved = libraries.save(job.actor(), job.libraryId(), null, candidate.draft());
        jdbc.update("INSERT INTO chapter_problem(problem_version_id,problem_id,dimension_id) VALUES (?,?,?)",
                saved.versionId(), saved.id(), job.dimensionId());
        jdbc.update("""
                UPDATE chapter_generation SET status='COMPLETED',message='已校验并加入题库',candidate_json=NULL,
                    problem_id=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?
                """, saved.id(), job.id());
        return true;
    }

    void fail(String id, String message) {
        jdbc.update("""
                UPDATE chapter_generation SET status='FAILED',message=?,candidate_json=NULL,updated_at=UTC_TIMESTAMP(6)
                WHERE id=? AND status IN ('QUEUED','RUNNING')
                """, message, id);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterrupted() {
        jdbc.update("""
                UPDATE chapter_generation SET status='FAILED',message='服务重启中断了出题，可重新生成',
                    candidate_json=NULL,updated_at=UTC_TIMESTAMP(6) WHERE status IN ('QUEUED','RUNNING')
                """);
    }
}
