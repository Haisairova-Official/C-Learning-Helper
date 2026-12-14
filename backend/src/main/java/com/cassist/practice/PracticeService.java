package com.cassist.practice;

import com.cassist.chapter.ChapterRules;
import com.cassist.chapter.ChapterCatalog;
import com.cassist.common.BusinessException;
import com.cassist.identity.AccessPolicy;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class PracticeService {
    private static final TypeReference<Map<String,Long>> TABS = new TypeReference<>() {};
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final ChapterRules rules;
    private final ChapterCatalog chapters;

    public PracticeService(JdbcTemplate jdbc, ObjectMapper json, ChapterRules rules, ChapterCatalog chapters) {
        this.jdbc = jdbc;
        this.json = json;
        this.rules = rules;
        this.chapters = chapters;
    }

    public record View(String chapterId, String chapterTitle, String dimensionTitle, boolean helpAvailable) {}
    public record Metrics(Long milliseconds, int guidanceCount, boolean usedHelp) {}

    @Transactional
    public View pulse(Actor actor, String assignment, String problem, String version,
            PracticeClock.Event event, String tab) {
        if (actor.role() != Role.STUDENT) AccessPolicy.forbidden();
        if (com.cassist.exam.ExamSessions.isExam(jdbc,assignment)) AccessPolicy.forbidden();
        var topic = chapters.context(version);
        var policy = rules.current(topic == null ? null : topic.chapterId());
        var state = lock(actor.id(), problem);
        state.pulse(event, tab, System.currentTimeMillis(), policy.timingStart());
        save(actor.id(), problem, state);
        boolean enabled = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT ai_enabled FROM assignment WHERE id=?", Boolean.class, assignment));

        return new View(topic == null ? null : topic.chapterId(),topic == null ? null : topic.chapterTitle(),
                topic == null ? null : topic.dimensionTitle(),
                enabled && state.eligible(policy.timingMode(),policy.crossSession()));
    }

    @Transactional
    public void requireHelp(Actor actor,String problem,String version) {
        if (actor.role() != Role.STUDENT) AccessPolicy.forbidden();
        var state = lock(actor.id(),problem);
        var topic = chapters.context(version);
        var policy = rules.current(topic == null ? null : topic.chapterId());
        state.advance(System.currentTimeMillis());
        if (!state.eligible(policy.timingMode(),policy.crossSession()))
            throw new BusinessException(HttpStatus.FORBIDDEN,"HELP_UNAVAILABLE","当前还不能使用“帮帮我！”");
    }

    /** Called only after authorization when the owner retrieves a completed, approved response. */
    @Transactional
    public void delivered(String analysis, Actor actor, String problem, boolean directHelp) {
        if (actor.role() != Role.STUDENT) return;
        int first = jdbc.update("""
                UPDATE ai_analysis SET delivered=TRUE WHERE id=? AND owner_id=? AND status='COMPLETED' AND delivered=FALSE
                """, analysis,actor.id());
        if (first == 0) return;
        lock(actor.id(),problem);
        if (directHelp) {
            jdbc.update("UPDATE practice_state SET help_used=TRUE WHERE student_id=? AND problem_id=?", actor.id(),problem);
        } else {
            jdbc.update("UPDATE practice_state SET ordinary_uses=ordinary_uses+1 WHERE student_id=? AND problem_id=?", actor.id(),problem);
        }
    }

    /** The submission transaction holds this lock until the new submission and its metrics are visible together. */
    @Transactional
    public Metrics submitted(String student,String problem,String version,String submissionId,Instant receivedAt) {
        var state = lock(student,problem);
        var topic = chapters.context(version);
        var policy = rules.current(topic == null ? null : topic.chapterId());
        state.advance(receivedAt.toEpochMilli());
        state.submit(submissionId,policy.timingEnd());
        save(student,problem,state);
        return new Metrics(state.duration(policy.timingMode(),policy.crossSession()),state.ordinaryUses,state.helpUsed);
    }

    @Transactional
    public void finished(String student,String problem,String submissionId,boolean accepted) {
        var pending = jdbc.query("SELECT * FROM practice_state WHERE student_id=? AND problem_id=? AND pending_clock_json IS NOT NULL FOR UPDATE",
                (r,n)->readClock(r),student,problem);
        if (!pending.isEmpty() && pending.getFirst().finish(submissionId,accepted)) {
            save(student,problem,pending.getFirst());
        }
    }

    private PracticeClock lock(String student,String problem) {
        jdbc.update("""
                INSERT INTO practice_state(student_id,problem_id) VALUES (?,?)
                ON DUPLICATE KEY UPDATE problem_id=VALUES(problem_id)
                """,student,problem);
        return jdbc.queryForObject("SELECT * FROM practice_state WHERE student_id=? AND problem_id=? FOR UPDATE",
                (r,n)->readClock(r),student,problem);
    }

    private PracticeClock readClock(ResultSet r) throws SQLException {
        var clock = new PracticeClock(millis(r,"first_at"),millis(r,"session_at"),millis(r,"last_at"),millis(r,"ended_at"),
                r.getLong("total_active_ms"),r.getLong("session_active_ms"),r.getLong("total_elapsed_ms"),
                r.getString("tabs_json")==null ? Map.of() : json.readValue(r.getString("tabs_json"),TABS),
                r.getInt("ordinary_uses"),r.getBoolean("help_used"));
        String pending = r.getString("pending_clock_json");
        if (pending != null) clock.pending = json.readValue(pending,PracticeClock.Checkpoint.class);
        return clock;
    }

    private void save(String student,String problem,PracticeClock state) {
        jdbc.update("""
                UPDATE practice_state SET first_at=?,session_at=?,last_at=?,ended_at=?,total_active_ms=?,
                  session_active_ms=?,total_elapsed_ms=?,tabs_json=?,pending_clock_json=? WHERE student_id=? AND problem_id=?
                """,utc(state.firstAt),utc(state.sessionAt),utc(state.lastAt),utc(state.endedAt),state.totalActive,
                state.sessionActive,state.totalElapsed,json.writeValueAsString(state.tabs),
                state.pending==null ? null : json.writeValueAsString(state.pending),student,problem);
    }
    private static Long millis(ResultSet row,String column) throws SQLException {
        LocalDateTime time = row.getObject(column,LocalDateTime.class);
        return time == null ? null : time.toInstant(ZoneOffset.UTC).toEpochMilli();
    }
    private static LocalDateTime utc(Long ms) {
        return ms==null ? null : LocalDateTime.ofInstant(Instant.ofEpochMilli(ms),ZoneOffset.UTC);
    }
}
