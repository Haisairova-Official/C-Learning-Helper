package com.cassist.exam;

import com.cassist.common.BusinessException;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

public final class ExamSessions {
    private ExamSessions() {}

    public static boolean isExam(JdbcTemplate jdbc, String assignment) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM teaching_exam WHERE assignment_id=?)",Boolean.class,assignment));
    }

    public static void requirePaper(JdbcTemplate jdbc, Actor actor, String assignment) {
        if (actor.role() == Role.STUDENT && isExam(jdbc,assignment))
            requireActive(jdbc,actor.id(),assignment,Instant.now(),false);
    }

    /** Submission admission and hand-in serialize on the same student's row. */
    public static boolean checkSubmission(JdbcTemplate jdbc,String student,String assignment,Instant received) {
        if (!isExam(jdbc,assignment)) return false;
        requireActive(jdbc,student,assignment,received,true);
        return true;
    }

    private static void requireActive(JdbcTemplate jdbc,String student,String assignment,Instant received,boolean lock) {
        var rows = jdbc.query("SELECT started_at,deadline,handed_in_at FROM exam_attempt WHERE assignment_id=? AND student_id=?"
                + (lock ? " FOR UPDATE" : ""), (r,n) -> {
            var time = LocalDateTime.ofInstant(received,ZoneOffset.UTC);
            return r.getObject(3) == null && !time.isBefore(r.getObject(1,LocalDateTime.class))
                    && time.isBefore(r.getObject(2,LocalDateTime.class));
        },assignment,student);
        if (rows.isEmpty() || !rows.getFirst())
            throw new BusinessException(HttpStatus.CONFLICT,"EXAM_NOT_ACTIVE","请在考试时间内进入考试并作答，交卷后无法继续作答");
    }
}
