package com.cassist.practice;

import com.cassist.identity.AccessPolicy;
import com.cassist.identity.CurrentActor;
import com.cassist.identity.Role;
import com.cassist.problem.TeachingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/practice")
public class PracticeController {
    private final CurrentActor actors;
    private final TeachingService teaching;
    private final PracticeService practice;

    public PracticeController(CurrentActor actors,TeachingService teaching,PracticeService practice) {
        this.actors=actors;
        this.teaching=teaching;
        this.practice=practice;
    }
    public record Pulse(@NotBlank @Size(max=36) String assignmentId, @NotBlank @Size(max=36) String problemId,
                        @NotBlank @Size(max=36) String problemVersionId, @NotNull PracticeClock.Event event,
                        @Pattern(regexp="[a-zA-Z0-9-]{1,64}") String tabId) {}

    @PostMapping("/pulse")
    public PracticeService.View pulse(@Valid @RequestBody Pulse input) {
        var actor=actors.require();
        if (actor.role()!=Role.STUDENT) AccessPolicy.forbidden();
        teaching.requireAssignedVersion(actor,input.assignmentId(),input.problemId(),input.problemVersionId());
        return practice.pulse(actor,input.assignmentId(),input.problemId(),input.problemVersionId(),
                input.event(),input.tabId()==null ? "default" : input.tabId());
    }
}
