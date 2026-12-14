package com.cassist.chapter;

import com.cassist.common.BusinessException;
import com.cassist.identity.AccessPolicy;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import com.cassist.problem.AssignmentSelectionService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChapterCatalog {
    public record Dimension(String id, String title) {}
    public record Chapter(String id, String title, List<Dimension> dimensions) {}
    public record Create(String title, List<String> dimensions) {}
    public record Context(String chapterId, String chapterTitle, String dimensionTitle) {}

    private final JdbcTemplate jdbc;
    private final AccessPolicy access;
    private final AssignmentSelectionService selection;

    public ChapterCatalog(JdbcTemplate jdbc, AccessPolicy access, AssignmentSelectionService selection) {
        this.jdbc = jdbc;
        this.access = access;
        this.selection = selection;
    }

    public List<Chapter> managed(Actor actor) {
        access.requireManager(actor);
        return actor.role() == Role.ADMIN ? list("1=1") : list("c.owner_id=?", actor.id());
    }

    public Chapter requireManaged(Actor actor, String id) {
        access.requireManager(actor);
        List<Chapter> rows = actor.role() == Role.ADMIN
                ? list("c.id=?", id) : list("c.id=? AND c.owner_id=?", id, actor.id());
        return requireChapter(rows);
    }

    @Transactional
    public Chapter create(Actor actor, Create input) {
        access.requireManager(actor);
        String title = normalized(input == null ? null : input.title(), 200);
        if (input.dimensions() == null || input.dimensions().isEmpty() || input.dimensions().size() > 24)
            throw invalid("每章须设置 1 至 24 个考查维度");
        Set<String> names = new LinkedHashSet<>();
        for (String dimension : input.dimensions()) {
            if (!names.add(normalized(dimension, 150))) throw invalid("同一章节内的维度名称须唯一");
        }
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO teaching_chapter(id,title,owner_id,created_at) VALUES(?,?,?,UTC_TIMESTAMP(6))",
                id, title, actor.id());
        List<Dimension> dimensions = new ArrayList<>();
        for (String name : names) {
            String dimensionId = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO chapter_dimension(id,chapter_id,title,position) VALUES(?,?,?,?)",
                    dimensionId, id, name, dimensions.size() + 1);
            dimensions.add(new Dimension(dimensionId, name));
        }
        return new Chapter(id, title, dimensions);
    }

    // Materialize the normal assignment draw for students who joined after publication.
    private void allocateMissingDraws(Actor actor) {
        if (actor.role() != Role.STUDENT) AccessPolicy.forbidden();
        List<String> missing = jdbc.queryForList("""
            SELECT a.id FROM assignment a
            WHERE NOT EXISTS(SELECT 1 FROM teaching_exam e WHERE e.assignment_id=a.id) AND a.selection_mode='PER_STUDENT_RANDOM' AND a.opens_at<=UTC_TIMESTAMP(6)
              AND EXISTS (SELECT 1 FROM assignment_class ac JOIN class_member cm ON cm.class_id=ac.class_id
                          WHERE ac.assignment_id=a.id AND cm.student_id=?)
              AND EXISTS (SELECT 1 FROM assignment_problem ap JOIN chapter_problem cp
                          ON cp.problem_version_id=ap.problem_version_id WHERE ap.assignment_id=a.id)
              AND NOT EXISTS (SELECT 1 FROM assignment_student_problem sp WHERE sp.assignment_id=a.id AND sp.student_id=?)
            ORDER BY a.id
            """, String.class, actor.id(), actor.id());
        for (String id : missing) selection.versions(actor, id);
    }

    private static final String VISIBLE = """
        EXISTS (SELECT 1 FROM chapter_dimension d2 JOIN chapter_problem cp ON cp.dimension_id=d2.id
          JOIN assignment_problem ap ON ap.problem_version_id=cp.problem_version_id
          JOIN assignment a ON a.id=ap.assignment_id
          JOIN assignment_class ac ON ac.assignment_id=a.id JOIN class_member cm ON cm.class_id=ac.class_id
          WHERE NOT EXISTS(SELECT 1 FROM teaching_exam e WHERE e.assignment_id=a.id) AND d2.chapter_id=c.id AND cm.student_id=? AND a.opens_at<=UTC_TIMESTAMP(6)
            AND (a.selection_mode<>'PER_STUDENT_RANDOM' OR EXISTS
                (SELECT 1 FROM assignment_student_problem sp WHERE sp.assignment_id=a.id
                   AND sp.student_id=cm.student_id AND sp.problem_version_id=cp.problem_version_id)))
        """;

    public List<Chapter> visible(Actor actor) {
        allocateMissingDraws(actor);
        return list(VISIBLE, actor.id());
    }

    public Chapter requireVisible(Actor actor, String id) {
        allocateMissingDraws(actor);
        return requireChapter(list("c.id=? AND " + VISIBLE, id, actor.id()));
    }

    public Context context(String versionId) {
        return jdbc.query("""
            SELECT c.id,c.title,d.title FROM chapter_problem p
            JOIN chapter_dimension d ON d.id=p.dimension_id JOIN teaching_chapter c ON c.id=d.chapter_id
            WHERE p.problem_version_id=?
            """, (rs, n) -> new Context(rs.getString(1), rs.getString(2), rs.getString(3)), versionId)
                .stream().findFirst().orElse(new Context(null, null, null));
    }

    private List<Chapter> list(String condition, Object... args) {
        return jdbc.query("""
            SELECT c.id,c.title,d.id,d.title FROM teaching_chapter c
            JOIN chapter_dimension d ON d.chapter_id=c.id WHERE
            """ + condition + " ORDER BY c.created_at DESC,c.id,d.position", rs -> {
                Map<String, Chapter> chapters = new LinkedHashMap<>();
                while (rs.next()) {
                    String id = rs.getString(1);
                    String title = rs.getString(2);
                    Chapter chapter = chapters.computeIfAbsent(id, key -> new Chapter(key, title, new ArrayList<>()));
                    chapter.dimensions().add(new Dimension(rs.getString(3), rs.getString(4)));
                }
                return List.copyOf(chapters.values());
            }, args);
    }

    private static Chapter requireChapter(List<Chapter> rows) {
        if (rows.isEmpty()) AccessPolicy.notFound();
        return rows.getFirst();
    }

    private static String normalized(String value, int limit) {
        if (value == null || value.isBlank() || value.strip().codePointCount(0, value.strip().length()) > limit)
            throw invalid("章节和维度须有名称，章节最多 200 字，维度最多 150 字");
        return value.strip();
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CHAPTER", message);
    }
}
