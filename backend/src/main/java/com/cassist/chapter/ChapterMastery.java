package com.cassist.chapter;

import com.cassist.identity.Actor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

@Service
public class ChapterMastery {
    public record Axis(String id, String title, Double score) {}
    public record Report(String id, String title, List<Axis> dimensions) {}
    private static final class Average {
        private double weightedScore;
        private double totalWeight;

        void add(double score, double weight) {
            weightedScore += score * weight;
            totalWeight += weight;
        }
        double rounded() { return Math.round(weightedScore / totalWeight * 10) / 10.0; }
    }

    private final JdbcTemplate jdbc;
    private final ChapterRules rules;
    private final ChapterCatalog catalog;

    public ChapterMastery(JdbcTemplate jdbc, ChapterRules rules, ChapterCatalog catalog) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.catalog = catalog;
    }

    public Report report(Actor actor, String chapterId) {
        var chapter = catalog.requireVisible(actor, chapterId);
        var policy = rules.current(chapterId);
        // Only these fixed orderings reach SQL. Selecting the representative attempt precedes the 20-question window.
        String attemptOrder = switch (policy.repeatPolicy()) {
            case "FIRST" -> "finished_at ASC,submitted_at ASC,id ASC";
            case "BEST" -> "internal_score DESC,finished_at DESC,submitted_at DESC,id DESC";
            default -> "finished_at DESC,submitted_at DESC,id DESC";
        };
        String sql = """
            WITH attempts AS (
                SELECT s.id,s.problem_id,s.submitted_at,s.finished_at,cp.dimension_id,
                    (LEAST(1,GREATEST(0,s.score / s.max_score)) * ?
                    + CASE WHEN s.practice_ms > 0 THEN LEAST(1,? * 60000.0 / s.practice_ms) ELSE 0 END * ?
                    + CASE WHEN s.practice_guidance IS NULL THEN 0
                           ELSE GREATEST(0,1 - s.practice_guidance / ?) END * ?)
                    / 10.0 * CASE WHEN s.practice_help OR ps.help_used THEN ? ELSE 1 END AS internal_score
                FROM submission s JOIN chapter_problem cp ON cp.problem_version_id=s.problem_version_id
                JOIN chapter_dimension d ON d.id=cp.dimension_id
                LEFT JOIN practice_state ps ON ps.student_id=s.student_id AND ps.problem_id=s.problem_id
                WHERE s.student_id=? AND d.chapter_id=? AND s.status='FINISHED' AND s.finished_at IS NOT NULL
                  AND s.score IS NOT NULL AND s.max_score>0
                  AND NOT EXISTS(SELECT 1 FROM teaching_exam e WHERE e.assignment_id=s.assignment_id)
            ), ranked_attempts AS (
                SELECT attempts.*,ROW_NUMBER() OVER (PARTITION BY dimension_id,problem_id ORDER BY %s) AS attempt_rank
                FROM attempts
            ), questions AS (
                SELECT dimension_id,internal_score,ROW_NUMBER() OVER
                    (PARTITION BY dimension_id ORDER BY finished_at DESC,submitted_at DESC,id DESC) AS newest
                FROM ranked_attempts WHERE attempt_rank=1
            )
                SELECT dimension_id,internal_score,
                    COUNT(*) OVER (PARTITION BY dimension_id) - newest + 1 AS position_in_window
                FROM questions WHERE newest<=20
            """.formatted(attemptOrder);
        Map<String, Average> scores = new HashMap<>();
        jdbc.query(sql, (RowCallbackHandler) rs -> scores.computeIfAbsent(rs.getString(1), key -> new Average())
                        .add(rs.getDouble(2), policy.weightAt(rs.getInt(3))),
                policy.resultWeight(), policy.targetMinutes(), policy.speedWeight(), policy.guidanceLimit(),
                policy.guidanceWeight(), policy.helpMultiplier(), actor.id(), chapterId);
        return new Report(chapter.id(), chapter.title(), chapter.dimensions().stream()
                .map(d -> new Axis(d.id(), d.title(), scores.containsKey(d.id()) ? scores.get(d.id()).rounded() : null)).toList());
    }
}
