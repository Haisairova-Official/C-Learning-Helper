package com.cassist.exam;

import com.cassist.common.BusinessException;
import com.cassist.identity.*;
import com.cassist.problem.AssignmentSelectionService;
import com.cassist.problem.TeachingService;
import java.sql.Connection;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="CASSIST_CHAPTER_TEST_DB",matches="true")
class ExamSessionsIntegrationTest {
    private SingleConnectionDataSource source;
    private Connection connection;
    private JdbcTemplate jdbc;
    private ExamService exams;
    private Actor student, teacher;
    private String group;
    private final Instant open=Instant.now().minusSeconds(60), close=Instant.now().plusSeconds(3600);

    @BeforeEach void classroom() throws Exception {
        source=new SingleConnectionDataSource(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"),true);
        connection=source.getConnection(); connection.setAutoCommit(false);
        jdbc=new JdbcTemplate(source);
        var access=new AccessPolicy(jdbc);
        exams=new ExamService(jdbc,access,new TeachingService(jdbc,access,JsonMapper.builder().build(),new AssignmentSelectionService(jdbc,access)));
        teacher=user(Role.TEACHER); student=user(Role.STUDENT); group=id();
        jdbc.update("INSERT INTO classroom(id,name,teacher_id,created_at) VALUES(?,'计时测试',?,UTC_TIMESTAMP())",group,teacher.id());
        enroll(student);
    }
    @AfterEach void cleanup() throws Exception {
        if (connection!=null) connection.rollback();
        if (source!=null) source.destroy();
    }
    private static String id() { return UUID.randomUUID().toString(); }
    private Actor user(Role role) {
        var actor=new Actor(id(),role);
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,role,enabled,created_at) VALUES(?,?,'测试','unused',?,TRUE,UTC_TIMESTAMP())",actor.id(),actor.id(),role.name());
        return actor;
    }
    private void enroll(Actor a) { jdbc.update("INSERT INTO class_member VALUES(?,?,UTC_TIMESTAMP())",group,a.id()); }
    private String exam(ExamService.Mode mode,Instant closesAt) {
        String set=id(), exam=id();
        jdbc.update("INSERT INTO problem_set(id,owner_id,title,created_at) VALUES(?,?,'测试',UTC_TIMESTAMP())",set,teacher.id());
        jdbc.update("INSERT INTO assignment(id,problem_set_id,owner_id,title,opens_at,closes_at,created_at) VALUES(?,?,?,'测试',?,?,UTC_TIMESTAMP())",
                exam,set,teacher.id(),LocalDateTime.ofInstant(open,ZoneOffset.UTC),LocalDateTime.ofInstant(closesAt,ZoneOffset.UTC));
        jdbc.update("INSERT INTO assignment_class VALUES(?,?)",exam,group);
        jdbc.update("INSERT INTO teaching_exam VALUES(?,?,?)",exam,mode.name(),mode==ExamService.Mode.UNIFIED?null:10);
        return exam;
    }
    @Test void separateAttemptsDoNotRestartAndAdmissionStopsAtHandInOrDeadline() {
        String id=exam(ExamService.Mode.INDIVIDUAL,close);
        var other=user(Role.STUDENT);
        assertThrows(BusinessException.class,()->exams.start(other,id));
        assertThrows(BusinessException.class,()->ExamSessions.requirePaper(jdbc,student,id));
        var first=exams.start(student,id);
        assertEquals(600,Duration.between(first.startedAt(),first.deadline()).toSeconds());
        assertEquals(first.deadline(),exams.start(student,id).deadline());
        assertTrue(ExamSessions.checkSubmission(jdbc,student.id(),id,first.deadline().minusMillis(1)));
        assertThrows(BusinessException.class,()->ExamSessions.checkSubmission(jdbc,student.id(),id,first.deadline()));
        enroll(other);
        assertEquals("ACTIVE",exams.start(other,id).status());
        assertEquals("SUBMITTED",exams.finish(student,id).status());
        assertEquals("SUBMITTED",exams.start(student,id).status());
        assertEquals("ACTIVE",exams.one(other,id).status());
        assertThrows(BusinessException.class,()->ExamSessions.checkSubmission(jdbc,student.id(),id,Instant.now()));
    }

    @Test void bothModesObserveTheOverallCutoffAndGradeAnExpiredAttempt() {
        for (var mode : ExamService.Mode.values()) {
            String id=exam(mode,Instant.now().plusSeconds(30));
            var row=exams.start(student,id);
            assertEquals(row.closesAt(),row.deadline());
            jdbc.update("UPDATE exam_attempt SET deadline=UTC_TIMESTAMP(6) WHERE assignment_id=? AND student_id=?",id,student.id());
            assertEquals("EXPIRED",exams.one(student,id).status());
            assertThrows(BusinessException.class,()->ExamSessions.requirePaper(jdbc,student,id));
            assertEquals(0,exams.one(student,id).score().signum());
        }
    }
}
