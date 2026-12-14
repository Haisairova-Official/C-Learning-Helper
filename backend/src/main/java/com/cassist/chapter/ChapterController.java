package com.cassist.chapter;

import com.cassist.identity.CurrentActor;
import com.cassist.problem.TeachingService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ChapterController {
    private final CurrentActor actors;
    private final ChapterCatalog catalog;
    private final ChapterRules rules;
    private final ChapterMastery mastery;
    private final TeachingService problems;

    public ChapterController(CurrentActor actors, ChapterCatalog catalog, ChapterRules rules, ChapterMastery mastery, TeachingService problems) {
        this.actors = actors;
        this.catalog = catalog;
        this.rules = rules;
        this.mastery = mastery;
        this.problems = problems;
    }

    @GetMapping("/teacher/chapters")
    public List<ChapterCatalog.Chapter> managed() { return catalog.managed(actors.require()); }

    @PostMapping("/teacher/chapters")
    @ResponseStatus(HttpStatus.CREATED)
    public ChapterCatalog.Chapter create(@RequestBody ChapterCatalog.Create input) {
        return catalog.create(actors.require(), input);
    }

    @GetMapping("/chapters")
    public List<ChapterCatalog.Chapter> chapters() { return catalog.visible(actors.require()); }

    @GetMapping("/chapters/{id}/mastery")
    public ChapterMastery.Report mastery(@PathVariable String id) { return mastery.report(actors.require(), id); }

    @GetMapping("/chapters/problem")
    public ChapterCatalog.Context context(@RequestParam String assignmentId,@RequestParam String problemId,
                                         @RequestParam String problemVersionId) {
        problems.requireAssignedVersion(actors.require(), assignmentId, problemId, problemVersionId);
        return catalog.context(problemVersionId);
    }

    @GetMapping("/admin/chapters/{id}/scoring")
    public ChapterRules.Policy scoring(@PathVariable String id) { return rules.forAdmin(actors.require(), id); }

    @PutMapping("/admin/chapters/{id}/scoring")
    public ChapterRules.Policy save(@PathVariable String id, @RequestBody ChapterRules.Policy input) {
        return rules.save(actors.require(), id, input);
    }

    @GetMapping("/admin/scoring-presets")
    public List<ChapterRules.Preset> presets() { return rules.presets(actors.require()); }

    @PostMapping("/admin/scoring-presets")
    @ResponseStatus(HttpStatus.CREATED)
    public ChapterRules.Preset preset(@RequestBody ChapterRules.PresetInput input) {
        return rules.createPreset(actors.require(), input);
    }
}
