package com.cassist.exam;

import com.cassist.identity.CurrentActor;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ExamController {
    private final ExamService exams;
    private final CurrentActor actors;
    ExamController(ExamService exams,CurrentActor actors) { this.exams=exams; this.actors=actors; }

    @GetMapping("/exams") public List<ExamService.View> list() { return exams.list(actors.require()); }
    @GetMapping("/exams/{id}") public ExamService.View get(@PathVariable String id) { return exams.one(actors.require(),id); }
    @PostMapping("/teacher/exams") @ResponseStatus(HttpStatus.CREATED)
    public ExamService.View publish(@RequestBody ExamService.Publish input) { return exams.publish(actors.requireProblemManager(),input); }
    @GetMapping("/teacher/exams/{id}/results")
    public com.cassist.common.PageResult<ExamService.Grade> grades(@PathVariable String id,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="50") int pageSize) {
        return exams.grades(actors.requireProblemManager(),id,page,pageSize);
    }
    @PostMapping("/exams/{id}/start") public ExamService.View start(@PathVariable String id) { return exams.start(actors.require(),id); }
    @PostMapping("/exams/{id}/finish") public ExamService.View finish(@PathVariable String id) { return exams.finish(actors.require(),id); }
}
