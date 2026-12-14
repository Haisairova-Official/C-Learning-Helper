package com.cassist.chapter;

import com.cassist.ai.AiProvider;
import com.cassist.ai.AiRuntime;
import com.cassist.common.BusinessException;
import com.cassist.identity.CurrentActor;
import com.cassist.judge.core.CompileLanguage;
import com.cassist.judge.submission.JudgeRuntime;
import com.cassist.problem.ProblemLibraryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/teacher/chapters/{chapterId}/generations")
public class ChapterGenerationController {
    public record Input(@NotBlank @Size(max=36) String dimensionId, @NotBlank @Size(max=36) String libraryId,
                        @NotNull CompileLanguage language, ExerciseDifficulty difficulty) {
        public Input { if (difficulty == null) difficulty = ExerciseDifficulty.BASIC; }
    }
    public record Accepted(String id, String status) {}

    private final CurrentActor actors;
    private final ChapterCatalog chapters;
    private final ProblemLibraryService libraries;
    private final GenerationJobs jobs;
    private final AiRuntime ai;
    private final JudgeRuntime judge;
    private final ExerciseGenerator generator;

    ChapterGenerationController(CurrentActor actors, ChapterCatalog chapters, ProblemLibraryService libraries,
                                GenerationJobs jobs, AiRuntime ai, JudgeRuntime judge, ExerciseGenerator generator) {
        this.actors = actors;
        this.chapters = chapters;
        this.libraries = libraries;
        this.jobs = jobs;
        this.ai = ai;
        this.judge = judge;
        this.generator = generator;
    }

    @GetMapping
    public List<GenerationJobs.Summary> list(@PathVariable String chapterId) {
        chapters.requireManaged(actors.requireProblemManager(), chapterId);
        return jobs.list(chapterId);
    }

    @PostMapping
    public ResponseEntity<Accepted> start(@PathVariable String chapterId, @Valid @RequestBody Input input) {
        var actor = actors.requireProblemManager();
        var chapter = chapters.requireManaged(actor, chapterId);
        var dimension = chapter.dimensions().stream().filter(d -> d.id().equals(input.dimensionId())).findFirst()
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_DIMENSION", "请选择本章的考查维度"));
        libraries.authorize(actor, input.libraryId());
        ai.requireGenerationProvider();
        judge.requireAvailable();
        var job = new GenerationJobs.Job(UUID.randomUUID().toString(), chapterId, dimension.id(),
                input.libraryId(), input.language().name(), input.difficulty(), actor);
        ai.submit(actor.id(), () -> jobs.enqueue(job), () -> run(job, chapter.title(), dimension.title(), input.language()));
        return ResponseEntity.accepted().body(new Accepted(job.id(), "QUEUED"));
    }

    private void run(GenerationJobs.Job job, String chapter, String dimension, CompileLanguage language) {
        try {
            generator.generate(chapter, dimension, language, job.difficulty(), jobs.recent(job),
                    (message, json) -> jobs.progress(job.id(), message, json), candidate -> jobs.completeIfNew(job, candidate));
        } catch (ExerciseGenerator.RepeatedExercise e) {
            jobs.fail(job.id(), "候选题的解法过于相似，本次没有添加新题。");
        } catch (ExerciseGenerator.CandidatesExhausted e) {
            jobs.fail(job.id(), e.getMessage() + "，本次没有添加新题。");
        } catch (AiProvider.ProviderException e) {
            String message = switch (e.failure()) {
                case AUTHENTICATION, QUOTA_EXCEEDED -> "AI 凭据或配额不可用，请联系管理员";
                case TIMEOUT, RATE_LIMITED -> "AI 服务繁忙或超时，请稍后重新生成";
                case INVALID_RESPONSE -> "AI 返回的题目或审题意见格式有误，可重新生成";
                case UNAVAILABLE -> "AI 服务暂时无法完成请求，请稍后重新生成";
                default -> "AI 未完成本次出题，可重新生成";
            };
            jobs.fail(job.id(), message);
        } catch (RuntimeException e) {
            jobs.fail(job.id(), "出题服务或评测服务未能完成校验，可重新生成");
        }
    }
}
