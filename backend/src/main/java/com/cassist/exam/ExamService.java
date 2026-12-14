package com.cassist.exam;

import com.cassist.common.BusinessException;
import com.cassist.common.PageResult;
import com.cassist.identity.*;
import com.cassist.problem.TeachingService;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Service
public class ExamService {
    enum Mode { UNIFIED, INDIVIDUAL }
    record Publish(String title,String classId,String libraryId,Instant opensAt,Instant closesAt,Mode mode,Integer durationMinutes) {}
    public record View(String id,String title,String className,Mode mode,Integer durationMinutes,Instant opensAt,Instant closesAt,
                       Instant startedAt,Instant deadline,Instant handedInAt,String status,Instant serverNow,BigDecimal score,boolean grading) {}

    private final JdbcTemplate jdbc;
    private final AccessPolicy access;
    private final TeachingService teaching;
    ExamService(JdbcTemplate jdbc,AccessPolicy access,TeachingService teaching) {
        this.jdbc=jdbc; this.access=access; this.teaching=teaching;
    }

    @Transactional
    public View publish(Actor actor,Publish input) {
        access.requireManager(actor);
        if (input.mode()==null || input.libraryId()==null || input.libraryId().isBlank() || input.classId()==null)
            throw invalid("请选择班级、题库和考试方式");
        if (input.opensAt()==null || input.closesAt()==null || !input.closesAt().isAfter(input.opensAt())
                || !input.closesAt().isAfter(Instant.now())) throw invalid("考试截止时间须晚于开考时间和当前时间");
        Integer minutes=input.mode()==Mode.INDIVIDUAL ? input.durationMinutes() : null;
        if (input.mode()==Mode.INDIVIDUAL && (minutes==null || minutes<1 || minutes>10080))
            throw invalid("个人考试时长须为 1 至 10080 分钟");
        var exam=teaching.publish(actor,new TeachingService.AssignmentRequest(input.title(),input.classId(),List.of(),
                input.opensAt(),input.closesAt(),input.libraryId(),"FULL",null,false,false));
        jdbc.update("INSERT INTO teaching_exam(assignment_id,mode,duration_minutes) VALUES(?,?,?)",exam.id(),input.mode().name(),minutes);
        return one(actor,exam.id());
    }

    private static final String DETAILS = """
        SELECT a.id,a.title,a.opens_at,a.closes_at,e.mode,e.duration_minutes,
               (SELECT GROUP_CONCAT(c.name ORDER BY c.name SEPARATOR '、') FROM assignment_class ac
                JOIN classroom c ON c.id=ac.class_id WHERE ac.assignment_id=a.id) AS class_name,
               p.started_at,p.deadline,p.handed_in_at
        FROM teaching_exam e JOIN assignment a ON a.id=e.assignment_id
        LEFT JOIN exam_attempt p ON p.assignment_id=a.id AND p.student_id=?
        """;
    public record Grade(String studentId,String name,int completedCount,int totalCount,BigDecimal score,BigDecimal maxScore,
                        String status,boolean grading) {}

    public PageResult<Grade> grades(Actor actor,String id,int page,int size) {
        access.requireAssignmentManage(actor,id);
        var exam=one(actor,id);
        var scores=teaching.results(actor,id,page,size);
        if (scores.items().isEmpty()) return new PageResult<>(List.of(),page,size,scores.total());
        var rows=scores.items();
        var members=new ArrayList<Object>();
        members.add(id);
        rows.forEach(row->members.add(row.studentId()));
        String places=String.join(",",Collections.nCopies(rows.size(),"?"));
        record Seat(Instant end, Instant handIn, boolean grading) {}
        var seats=new HashMap<String,Seat>();
        jdbc.query("""
                SELECT p.student_id,p.deadline,p.handed_in_at,
                    EXISTS(SELECT 1 FROM submission s WHERE s.assignment_id=p.assignment_id AND s.student_id=p.student_id
                      AND s.status IN ('QUEUED','COMPILING','RUNNING')) AS grading
                FROM exam_attempt p WHERE p.assignment_id=? AND p.student_id IN (
                """+places+")",(org.springframework.jdbc.core.RowCallbackHandler)r -> seats.put(r.getString(1),
                    new Seat(time(r,"deadline"),time(r,"handed_in_at"),r.getBoolean("grading"))),members.toArray());
        return new PageResult<>(rows.stream().map(row->{
            var seat=seats.get(row.studentId());
            String status=studentStatus(exam.serverNow(),exam.opensAt(),exam.closesAt(),
                    seat==null ? null : seat.end(),seat==null ? null : seat.handIn());
            return new Grade(row.studentId(),row.name(),row.completedCount(),row.totalCount(),row.score(),
                    row.maxScore(),status,seat!=null && seat.grading());
        }).toList(),page,size,scores.total());
    }

    public List<View> list(Actor actor) {
        String condition=switch(actor.role()) {
            case ADMIN -> "1=1";
            case TEACHER -> "a.owner_id=?";
            case STUDENT -> "EXISTS(SELECT 1 FROM assignment_class ac JOIN class_member cm ON cm.class_id=ac.class_id WHERE ac.assignment_id=a.id AND cm.student_id=?)";
        };
        Object[] args=actor.role()==Role.ADMIN ? new Object[]{actor.id()} : new Object[]{actor.id(),actor.id()};
        return jdbc.query(DETAILS+" WHERE "+condition+" ORDER BY a.opens_at DESC,a.id",(r,n)->view(r,actor),args);
    }

    public View one(Actor actor,String id) {
        access.requireAssignmentRead(actor,id);
        var rows=jdbc.query(DETAILS+" WHERE a.id=?",(r,n)->view(r,actor),actor.id(),id);
        if (rows.isEmpty()) AccessPolicy.notFound();
        return rows.getFirst();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public View start(Actor actor,String id) {
        if (actor.role()!=Role.STUDENT) AccessPolicy.forbidden();
        var exam=one(actor,id);
        Instant now=Instant.now();
        if (now.isBefore(exam.opensAt()) || !now.isBefore(exam.closesAt())) throw invalid("当前不在考试开放时间内");
        Instant end=exam.closesAt();
        if (exam.mode()==Mode.INDIVIDUAL) {
            Instant personal=now.plusSeconds(60L*exam.durationMinutes());
            if (personal.isBefore(end)) end=personal;
        }
        jdbc.update("""
            INSERT INTO exam_attempt(assignment_id,student_id,started_at,deadline) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE assignment_id=VALUES(assignment_id)
            """,id,actor.id(),utc(now),utc(end));
        return one(actor,id);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public View finish(Actor actor,String id) {
        if (actor.role()!=Role.STUDENT) AccessPolicy.forbidden();
        var exam=one(actor,id);
        if (exam.startedAt()==null) throw invalid("请先开始考试");
        jdbc.update("""
            UPDATE exam_attempt SET handed_in_at=UTC_TIMESTAMP(6)
            WHERE assignment_id=? AND student_id=? AND handed_in_at IS NULL AND deadline>UTC_TIMESTAMP(6)
            """,id,actor.id());
        return one(actor,id);
    }

    private View view(ResultSet r,Actor actor) throws SQLException {
        Instant now=Instant.now(), open=time(r,"opens_at"), close=time(r,"closes_at");
        Instant start=time(r,"started_at"), deadline=time(r,"deadline"), finish=time(r,"handed_in_at");
        String status=actor.role()==Role.STUDENT ? studentStatus(now,open,close,deadline,finish)
                : now.isBefore(open) ? "UPCOMING" : now.isBefore(close) ? "OPEN" : "CLOSED";
        String id=r.getString("id");
        BigDecimal grade=switch (status) {
            case "EXPIRED","SUBMITTED" -> teaching.ownPoints(actor,id);
            case "ABSENT" -> BigDecimal.ZERO;
            default -> null;
        };
        boolean grading=grade!=null && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM submission WHERE student_id=? AND assignment_id=? AND status IN ('QUEUED','COMPILING','RUNNING'))
                """,Boolean.class,actor.id(),id));
        return new View(id,r.getString("title"),r.getString("class_name"),Mode.valueOf(r.getString("mode")),
                (Integer)r.getObject("duration_minutes"),open,close,start,deadline,finish,status,now,grade,grading);
    }

    private static String studentStatus(Instant now,Instant open,Instant close,Instant deadline,Instant finish) {
        if (now.isBefore(open)) return "UPCOMING";
        if (finish!=null) return "SUBMITTED";
        if (deadline!=null) return now.isBefore(deadline) ? "ACTIVE" : "EXPIRED";
        return now.isBefore(close) ? "AVAILABLE" : "ABSENT";
    }

    private static LocalDateTime utc(Instant at) { return LocalDateTime.ofInstant(at,ZoneOffset.UTC); }
    private static Instant time(ResultSet r,String column) throws SQLException {
        var v=r.getObject(column,LocalDateTime.class); return v==null ? null : v.toInstant(ZoneOffset.UTC);
    }
    private static BusinessException invalid(String message) { return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_EXAM",message); }
}
