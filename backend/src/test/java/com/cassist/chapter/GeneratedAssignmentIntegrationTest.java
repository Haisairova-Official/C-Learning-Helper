package com.cassist.chapter;

import com.cassist.ai.AiRuntime;
import com.cassist.common.BusinessException;
import com.cassist.identity.*;
import com.cassist.judge.core.CompileLanguage;
import com.cassist.judge.submission.JudgeRuntime;
import com.cassist.problem.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.transaction.TransactionDefinition;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** An explicitly designated disposable MariaDB instance and existing isolated judge are required. */
@EnabledIfEnvironmentVariable(named="CASSIST_CHAPTER_DB_INTEGRATION", matches="true")
class GeneratedAssignmentIntegrationTest {
    @Test void onlyRepairedExerciseIsStoredPublishedAndShownToItsClass() {
        var ds = new DriverManagerDataSource(System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        Flyway.configure().dataSource(ds).load().migrate();
        var jdbc = new JdbcTemplate(ds);
        var transactions = new TransactionTemplate(new DataSourceTransactionManager(ds));
        transactions.executeWithoutResult(tx -> {
            var judge = new JudgeRuntime(true, System.getenv("JUDGE_BASE_URL"), System.getenv("JUDGE_TOKEN"));
            try {
                runScenario(jdbc, judge);
            } finally {
                judge.close();
                tx.setRollbackOnly();
            }
        });
    }

    @Test void racingJobsCanOnlyStoreOneCopyInTheSameLibrary() throws Exception {
        var ds = new DriverManagerDataSource(System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        Flyway.configure().dataSource(ds).load().migrate();
        var jdbc = new JdbcTemplate(ds);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var teacher = user(jdbc, Role.TEACHER);
        var access = new AccessPolicy(jdbc);
        var selection = new AssignmentSelectionService(jdbc, access);
        var teaching = new TeachingService(jdbc,access,JsonMapper.builder().build(),selection);
        var libraries = new ProblemLibraryService(jdbc,access,teaching);
        String library = libraries.create(teacher,"并发查重验证").id();
        var chapter = new ChapterCatalog(jdbc,access,selection).create(teacher,new ChapterCatalog.Create("查找",List.of("下标")));
        var jobs = new GenerationJobs(jdbc,libraries);
        var candidate = ExerciseCandidate.parse(ExerciseGeneratorTest.candidate(ExerciseGeneratorTest.FIRST_MATCH),CompileLanguage.C17);
        var ready = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var runs = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i=0; i<2; i++) {
                var job = new GenerationJobs.Job(UUID.randomUUID().toString(),chapter.id(),chapter.dimensions().getFirst().id(),library,"C17",ExerciseDifficulty.BASIC,teacher);
                jobs.enqueue(job);
                jobs.progress(job.id(),"查重",null);
                runs.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(ready.await(5,TimeUnit.SECONDS));
                    return tx.execute(status -> jobs.completeIfNew(job,candidate));
                }));
            }
            assertNotEquals(runs.get(0).get(12,TimeUnit.SECONDS),runs.get(1).get(12,TimeUnit.SECONDS));
            assertEquals(1,libraries.detail(teacher,library).problems().size());
        } finally {
            tx.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM chapter_generation WHERE chapter_id=?",chapter.id());
                jdbc.update("DELETE FROM chapter_problem WHERE dimension_id=?",chapter.dimensions().getFirst().id());
                jdbc.update("DELETE FROM library_problem WHERE library_id=?",library);
                jdbc.update("DELETE FROM problem_library WHERE id=?",library);
                jdbc.update("DELETE FROM chapter_dimension WHERE chapter_id=?",chapter.id());
                jdbc.update("DELETE FROM teaching_chapter WHERE id=?",chapter.id());
                for (var table : List.of("test_case","problem_sample"))
                    jdbc.update("DELETE FROM "+table+" WHERE problem_version_id IN (SELECT v.id FROM problem_version v JOIN problem p ON p.id=v.problem_id WHERE p.owner_id=?)",teacher.id());
                jdbc.update("DELETE FROM problem_version WHERE problem_id IN (SELECT id FROM problem WHERE owner_id=?)",teacher.id());
                jdbc.update("DELETE FROM problem WHERE owner_id=?",teacher.id());
                jdbc.update("DELETE FROM app_user WHERE id=?",teacher.id());
            });
        }
    }

    private void runScenario(JdbcTemplate jdbc, JudgeRuntime judge) {
        var teacher = user(jdbc, Role.TEACHER);
        var student = user(jdbc, Role.STUDENT);
        var unrelated = user(jdbc, Role.STUDENT);
        var access = new AccessPolicy(jdbc);
        var selection = new AssignmentSelectionService(jdbc, access);
        var json = JsonMapper.builder().build();
        var teaching = new TeachingService(jdbc, access, json, selection);
        var libs = new ProblemLibraryService(jdbc, access, teaching);
        var chapters = new ChapterCatalog(jdbc, access, selection);
        var jobs = new GenerationJobs(jdbc, libs);
        var library = libs.create(teacher, "测试题库");
        var chapter = chapters.create(teacher, new ChapterCatalog.Create("查找", List.of("重复元素")));
        String dimension = chapter.dimensions().getFirst().id();
        var ai = mock(AiRuntime.class);
        var actor = mock(CurrentActor.class);
        when(actor.requireProblemManager()).thenReturn(teacher);
        AtomicInteger count = new AtomicInteger();
        try {
            when(ai.reviewExercise(anyString(),anyMap())).thenReturn(new AiRuntime.ExerciseReview(false,""));
            when(ai.generateExercise(anyString(), anyMap())).thenAnswer(call -> {
                assertEquals(0, libs.detail(teacher,library.id()).problems().size());
                String correct = ExerciseGeneratorTest.FIRST_MATCH;
                return ExerciseGeneratorTest.candidate(count.incrementAndGet() == 1 ? correct.replace("printf(\"%d\", i)", "printf(\"%d\", i+1)") : correct);
            });
        } catch (com.cassist.ai.AiProvider.ProviderException e) {throw new AssertionError(e);}
        doAnswer(call -> {
            call.getArgument(1, Runnable.class).run();
            call.getArgument(2, Runnable.class).run();
            return null;
        }).when(ai).submit(eq(teacher.id()), any(), any());
        var controller = new ChapterGenerationController(actor, chapters, libs, jobs, ai, judge, new ExerciseGenerator(ai, judge, 2));
        var started = controller.start(chapter.id(), new ChapterGenerationController.Input(dimension, library.id(), CompileLanguage.C17, null)).getBody();
        assertNotNull(started);
        var job = controller.list(chapter.id()).getFirst();
        assertEquals(started.id(), job.id());
        assertEquals("BASIC", job.difficulty());
        assertEquals("COMPLETED", job.status(), job.message());
        assertEquals(2, count.get());
        assertNull(jdbc.queryForObject("SELECT candidate_json FROM chapter_generation WHERE id=?",String.class,job.id()));
        var verified = libs.detail(teacher,library.id()).problems().getFirst();
        assertEquals(dimension, jdbc.queryForObject("SELECT dimension_id FROM chapter_problem WHERE problem_version_id=?",String.class,verified.versionId()));
        assertThrows(BusinessException.class, () -> teaching.saveProblem(teacher,verified.id(),verified));
        String classroom = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO classroom(id,name,teacher_id,created_at) VALUES(?,'测试班',?,UTC_TIMESTAMP(6))",classroom,teacher.id());
        jdbc.update("INSERT INTO class_member(class_id,student_id,joined_at) VALUES(?,?,UTC_TIMESTAMP(6))",classroom,student.id());
        var assignment = teaching.publish(teacher, new TeachingService.AssignmentRequest("练习",classroom,List.of(verified.id()),
                Instant.now().minusSeconds(300),Instant.now().plusSeconds(300)));
        String studentView = json.writeValueAsString(teaching.studentProblem(student,assignment.id(),verified.id()));
        assertTrue(studentView.contains("第一次出现的位置"));
        assertFalse(studentView.contains("referenceAnswer"));
        assertFalse(studentView.contains("testCases"));
        assertFalse(studentView.contains("1 3 3 3 8"));
        assertEquals(chapter.id(),chapters.visible(student).getFirst().id());
        assertTrue(chapters.visible(unrelated).isEmpty());
        assertTrue(jobs.list(chapter.id()).getFirst().inLibrary());
        var crossLibrary = libs.create(teacher, "另一个库");
        libs.add(teacher,crossLibrary.id(),List.of(verified.id()));
        var otherTeacher = user(jdbc,Role.TEACHER);
        assertThrows(BusinessException.class, () -> libs.removeProblem(otherTeacher,library.id(),verified.id()));
        assertThrows(BusinessException.class, () -> libs.delete(student,library.id()));
        libs.removeProblem(teacher,library.id(),verified.id());
        assertTrue(libs.detail(teacher,library.id()).problems().isEmpty());
        assertFalse(jobs.list(chapter.id()).getFirst().inLibrary());
        assertEquals(1,libs.detail(teacher,crossLibrary.id()).problems().size());
        libs.delete(teacher,crossLibrary.id());
        assertThrows(BusinessException.class, () -> libs.detail(teacher,crossLibrary.id()));
        assertThrows(BusinessException.class, () -> libs.save(teacher,crossLibrary.id(),null,verified));
        assertTrue(libs.list(teacher,1,100,"另一个库").items().isEmpty());
        assertEquals(verified.versionId(),teaching.studentProblem(student,assignment.id(),verified.id()).versionId());
        assertThrows(BusinessException.class, () -> teaching.studentProblem(unrelated, assignment.id(), verified.id()));
    }

    private Actor user(JdbcTemplate jdbc, Role role) {
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,role,enabled,created_at) VALUES(?,?,?,'disabled-test-login',?,TRUE,UTC_TIMESTAMP(6))",id,id,"集成验证",role.name());
        return new Actor(id, role);
    }
}
