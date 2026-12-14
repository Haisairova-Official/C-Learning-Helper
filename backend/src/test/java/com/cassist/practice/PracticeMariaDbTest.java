package com.cassist.practice;

import com.cassist.chapter.ChapterCatalog;
import com.cassist.chapter.ChapterRules;
import com.cassist.common.BusinessException;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** A dedicated disposable MariaDB, supplied only for integration validation. */
@EnabledIfEnvironmentVariable(named="CASSIST_PRACTICE_TEST_DB",matches="true")
class PracticeMariaDbTest {
    @Test void grantsOnlyOnceAndStoresPrivateSubmissionMetrics() throws Exception {
        var ds=new DriverManagerDataSource(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"));
        Flyway.configure().dataSource(ds).load().migrate();
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var mapper=JsonMapper.builder().build();
        var service=new PracticeService(jdbc,mapper,new ChapterRules(jdbc,mapper),mock(ChapterCatalog.class));
        var student=new Actor(UUID.randomUUID().toString(),Role.STUDENT);
        var p=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,role,created_at) VALUES(?,?,?,?,'STUDENT',UTC_TIMESTAMP())",
                student.id(),student.id(),"计时测试","disabled");
        jdbc.update("INSERT INTO problem(id,owner_id,title,created_at,updated_at) VALUES(?,?,?,UTC_TIMESTAMP(),UTC_TIMESTAMP())",p,student.id(),"计时测试");
        var time=LocalDateTime.now(ZoneOffset.UTC).minusMinutes(10);
        jdbc.update("""
                INSERT INTO practice_state(student_id,problem_id,first_at,session_at,last_at,ended_at,total_active_ms,session_active_ms,ordinary_uses)
                VALUES(?,?,?,?,?,?,300000,300000,5)
                """,student.id(),p,time,time,time,time);
        var guidance=UUID.randomUUID().toString();
        var help=UUID.randomUUID().toString();
        for (String id : new String[]{guidance,help}) {
            jdbc.update("INSERT INTO ai_analysis(id,owner_id,status,payload_json,created_at,updated_at) VALUES(?,?,'COMPLETED','{}',UTC_TIMESTAMP(),UTC_TIMESTAMP())",id,student.id());
        }
        assertThrows(BusinessException.class,()->tx.executeWithoutResult(s->service.requireHelp(student,p,"v")));
        try (var pool=Executors.newFixedThreadPool(4)) {
            var all=new java.util.ArrayList<Future<?>>();
            for (int i=0;i<8;i++) all.add(pool.submit(()->tx.executeWithoutResult(s->service.delivered(guidance,student,p,false))));
            for (var future:all) future.get(10,TimeUnit.SECONDS);
        }
        assertThrows(BusinessException.class,()->tx.executeWithoutResult(s->service.requireHelp(student,p,"v")));
        jdbc.update("UPDATE practice_state SET total_active_ms=300001 WHERE student_id=? AND problem_id=?",student.id(),p);
        tx.executeWithoutResult(s->service.requireHelp(student,p,"v"));
        var before=tx.execute(s->service.submitted(student.id(),p,"v",UUID.randomUUID().toString(),java.time.Instant.now()));
        assertEquals(6,before.guidanceCount());
        assertFalse(before.usedHelp());
        tx.executeWithoutResult(s->service.delivered(help,student,p,true));
        tx.executeWithoutResult(s->service.delivered(help,student,p,true));
        var after=tx.execute(s->service.submitted(student.id(),p,"v",UUID.randomUUID().toString(),java.time.Instant.now()));
        assertTrue(after.usedHelp());
        assertEquals(6,after.guidanceCount());
        assertEquals(300001L,after.milliseconds());

        // Serialize and reload the pending checkpoint on a different JDBC connection.
        var selected=mock(ChapterRules.class);
        org.mockito.Mockito.when(selected.current(null)).thenReturn(
                new ChapterRules.Policy("OPEN","ACCEPTED","ACTIVE","SUM",80,10,10,20,6,0.35,1,"LATEST"));
        var untilAccepted=new PracticeService(jdbc,mapper,selected,mock(ChapterCatalog.class));
        jdbc.update("UPDATE practice_state SET ended_at=NULL WHERE student_id=? AND problem_id=?",student.id(),p);
        var acceptedSnapshot=tx.execute(s->untilAccepted.submitted(student.id(),p,"v","accepted-check",java.time.Instant.now()));
        tx.executeWithoutResult(s->untilAccepted.finished(student.id(),p,"stale-result",true));
        assertNotNull(jdbc.queryForObject("SELECT pending_clock_json FROM practice_state WHERE student_id=? AND problem_id=?",
                String.class,student.id(),p));
        tx.executeWithoutResult(s->untilAccepted.finished(student.id(),p,"accepted-check",true));
        assertEquals(acceptedSnapshot.milliseconds(),jdbc.queryForObject(
                "SELECT total_active_ms FROM practice_state WHERE student_id=? AND problem_id=? AND ended_at IS NOT NULL AND pending_clock_json IS NULL",
                Long.class,student.id(),p));
    }
}
