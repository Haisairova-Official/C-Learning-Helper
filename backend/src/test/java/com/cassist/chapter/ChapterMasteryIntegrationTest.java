package com.cassist.chapter;

import com.cassist.common.BusinessException;
import com.cassist.identity.*;
import com.cassist.problem.AssignmentSelectionService;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

/** Requires a migrated disposable MariaDB. All fixture writes are in a rolled-back transaction. */
@EnabledIfEnvironmentVariable(named="CASSIST_CHAPTER_TEST_DB", matches="true")
class ChapterMasteryIntegrationTest {
    private SingleConnectionDataSource ds;
    private Connection connection;
    private JdbcTemplate jdbc;
    private ChapterCatalog catalog;
    private ChapterRules rules;
    private ChapterMastery mastery;
    private Actor teacher, student, other;
    private final Actor admin = new Actor("test-admin",Role.ADMIN);
    private final String assignment=id();
    private final LocalDateTime epoch=LocalDateTime.of(2020,1,1,0,0);

    @BeforeEach void setUp() throws Exception {
        ds=new SingleConnectionDataSource(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"),true);
        connection=ds.getConnection();
        connection.setAutoCommit(false);
        jdbc=new JdbcTemplate(ds);
        var access=new AccessPolicy(jdbc);
        catalog=new ChapterCatalog(jdbc,access,new AssignmentSelectionService(jdbc,access));
        rules=new ChapterRules(jdbc,JsonMapper.builder().build());
        mastery=new ChapterMastery(jdbc,rules,catalog);
        teacher=user(Role.TEACHER);
        student=user(Role.STUDENT);
        other=user(Role.STUDENT);
        String group=id(), set=id();
        jdbc.update("INSERT INTO classroom(id,name,teacher_id,created_at) VALUES(?,'测试班',?,UTC_TIMESTAMP())",group,teacher.id());
        for (Actor a:List.of(student,other))
            jdbc.update("INSERT INTO class_member VALUES(?,?,UTC_TIMESTAMP())",group,a.id());
        jdbc.update("INSERT INTO problem_set(id,owner_id,title,created_at) VALUES(?,?,'练习',UTC_TIMESTAMP())",set,teacher.id());
        jdbc.update("INSERT INTO assignment(id,problem_set_id,owner_id,title,opens_at,closes_at,created_at) VALUES(?,?,?,'练习',?,UTC_TIMESTAMP(),?)",assignment,set,teacher.id(),epoch,epoch);
        jdbc.update("INSERT INTO assignment_class VALUES(?,?)",assignment,group);

    }

    @AfterEach void cleanup() throws Exception {
        if (connection!=null) connection.rollback();
        if (ds!=null) ds.destroy();
    }

    @Test void isolatesAxesAndStudentsAndRanksTwentyDistinctQuestions() {
        var chapter=catalog.create(teacher,new ChapterCatalog.Create("查找",List.of("边界","区间")));
        var second=catalog.create(teacher,new ChapterCatalog.Create("二分",List.of("边界")));
        configure(chapter.id(),"LATEST");
        configure(second.id(),"LATEST");
        String axis=chapter.dimensions().getFirst().id();
        String tenth=null,latest=null;
        for (int i=1;i<=21;i++) {
            String p=question(axis,i);
            if (i==10) tenth=p;
            if (i==21) latest=p;
            attempt(student,p,i,i<=10||i==21?100:0);
        }
        var outside=question(second.dimensions().getFirst().id(),22);
        attempt(student,outside,24,80);
        assertEquals(3.1,axis(student,chapter));
        assertNull(mastery.report(student,chapter.id()).dimensions().get(1).score());
        assertNull(axis(other,chapter));
        assertEquals(8.0,axis(student,second));

        attempt(student,tenth,22,0);
        attempt(student,tenth,23,0);
        assertEquals(2.6,axis(student,chapter));
        configure(chapter.id(),"FIRST");
        assertEquals(3.1,axis(student,chapter));
        configure(chapter.id(),"BEST");
        assertEquals(3.1,axis(student,chapter));
        jdbc.update("INSERT INTO practice_state(student_id,problem_id,help_used) VALUES(?,?,TRUE)",student.id(),latest);
        assertEquals(2.5,axis(student,chapter));
        var weights = java.util.stream.IntStream.rangeClosed(1,20).mapToObj(i -> i==20 ? 1000.0 : i).toList();
        rules.save(admin,chapter.id(),new ChapterRules.Policy("OPEN","SUBMIT","ACTIVE","SUM",100,0,0,20,6,.35,1,"BEST",weights));
        assertEquals(3.3,axis(student,chapter));
        assertEquals(100,jdbc.queryForObject("SELECT score FROM submission WHERE student_id=? AND problem_id=?",Integer.class,student.id(),latest));
        var preset = rules.createPreset(admin,new ChapterRules.PresetInput("双章预设",rules.forAdmin(admin,chapter.id())));
        assertEquals("LATEST",rules.forAdmin(admin,second.id()).repeatPolicy());
        assertEquals(8.0,axis(student,second));
        assertTrue(rules.presets(admin).contains(preset));
        rules.save(admin,second.id(),preset.policy());
        configure(second.id(),"FIRST");
        assertEquals("BEST",rules.forAdmin(admin,chapter.id()).repeatPolicy());
        assertEquals("BEST",rules.presets(admin).stream().filter(p -> p.id().equals(preset.id())).findFirst().orElseThrow().policy().repeatPolicy());
        var outsider=user(Role.STUDENT);
        assertTrue(catalog.visible(outsider).isEmpty());
        assertThrows(BusinessException.class,() -> mastery.report(outsider,chapter.id()));
    }

    @Test void onlyAssignedVersionsExposeChapterNamesAndMissingDrawsArePersisted() {
        var left=catalog.create(teacher,new ChapterCatalog.Create("左",List.of("维度")));
        var right=catalog.create(teacher,new ChapterCatalog.Create("右",List.of("维度")));
        question(left.dimensions().getFirst().id(),1);
        question(right.dimensions().getFirst().id(),2);
        jdbc.update("UPDATE assignment SET selection_mode='PER_STUDENT_RANDOM',draw_count=1 WHERE id=?",assignment);
        var visible=catalog.visible(student);
        assertEquals(1,visible.size());
        assertEquals(visible,catalog.visible(student));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM assignment_student_problem WHERE student_id=?",Integer.class,student.id()));
        var hidden=left.id().equals(visible.getFirst().id())?right:left;
        assertThrows(BusinessException.class,()->mastery.report(student,hidden.id()));
        jdbc.update("UPDATE assignment SET opens_at=DATE_ADD(UTC_TIMESTAMP(), INTERVAL 1 DAY),closes_at=DATE_ADD(UTC_TIMESTAMP(), INTERVAL 2 DAY) WHERE id=?",assignment);
        assertTrue(catalog.visible(student).isEmpty());
    }

    private static String id() { return UUID.randomUUID().toString(); }
    private Actor user(Role role) {
        var actor=new Actor(id(),role);
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,role,enabled,created_at) VALUES(?,?,?,'unused',?,TRUE,UTC_TIMESTAMP())",actor.id(),actor.id(),role.name(),role.name());
        return actor;
    }
    private String question(String dimension,int position) {
        String id=id();
        jdbc.update("INSERT INTO problem VALUES(?,?,'题','PUBLISHED',?,?)",id,teacher.id(),epoch,epoch);
        jdbc.update("INSERT INTO problem_version(id,problem_id,version_number,title,statement,input_description,output_description,created_at) VALUES(?,?,1,'题','题','输入','输出',?)",id,id,epoch);
        jdbc.update("INSERT INTO chapter_problem VALUES(?,?,?)",id,id,dimension);
        jdbc.update("INSERT INTO assignment_problem VALUES(?,?,?)",assignment,id,position);
        return id;
    }
    private void attempt(Actor actor,String problem,int day,int score) {
        var timestamp=epoch.plusDays(day);
        jdbc.update("""
            INSERT INTO submission(id,student_id,assignment_id,problem_id,problem_version_id,source_code,source_hash,
                language,status,verdict,score,max_score,idempotency_key,request_hash,submitted_at,finished_at,practice_ms,practice_guidance,practice_help)
            VALUES(?,?,?,?,?,'','0','C17','FINISHED','ACCEPTED',?,100,?,'0',?,?,1200,0,FALSE)
            """,id(),actor.id(),assignment,problem,problem,score,id(),timestamp,timestamp);
    }
    private void configure(String chapterId,String repeat) {
        rules.save(admin,chapterId,new ChapterRules.Policy("OPEN","SUBMIT","ACTIVE","SUM",100,0,0,20,6,.35,1,repeat));
    }
    private Double axis(Actor a,ChapterCatalog.Chapter c) {
        return mastery.report(a,c.id()).dimensions().getFirst().score();
    }
}
