package com.cassist.chapter;

import com.cassist.ai.AiProvider;
import com.cassist.ai.AiRuntime;
import com.cassist.judge.core.CompileLanguage;
import com.cassist.judge.core.JudgeEngine;
import com.cassist.judge.protocol.GoJudgeResult;
import com.cassist.judge.protocol.GoJudgeTransport;
import com.cassist.judge.submission.JudgeRuntime;
import com.cassist.problem.PrivateTestCase;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExerciseGeneratorTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final String FIRST_MATCH = """
            #include <stdio.h>
            int main(void) {
                int n, key, a[30];
                if (scanf("%d%d", &n, &key) != 2 || n < 0 || n > 30) return 1;
                for (int i = 0; i < n; ++i) if (scanf("%d", &a[i]) != 1) return 1;
                for (int i = 0; i < n; ++i) if (a[i] == key) { printf("%d", i); return 0; }
                puts("-1"); return 0;
            }
            """;
    static JsonNode candidate(String reference) {
        return JSON.valueToTree(Map.of("title", "第一次出现的位置", "statement", "给定一个数组和一个目标值，输出目标值首次出现的下标。",
                "inputDescription", "读取长度、目标与整数数组。", "outputDescription", "未找到时输出 -1；下标从零开始。",
                "comparisonMode", "EXACT", "referenceAnswer", reference,
                "samples", List.of(Map.of("input", "1 3\n3", "output", "0")),
                "hiddenCases", List.of(Map.of("input", "5 3\n1 3 3 3 8", "output", "1"), Map.of("input", "0 3\n", "output", "-1"))));
    }

    private static final class SimulatedJudge implements GoJudgeTransport {
        int compiles, executions, deletions;
        public GoJudgeResult execute(Map<String, Object> request) {
            JsonNode cmd = JSON.valueToTree(request).at("/cmd/0");
            if (!"./main".equals(cmd.at("/args/0").asString())) {
                compiles++;
                return new GoJudgeResult("Accepted", 0, 10L, 1024L, 10L, Map.of(), Map.of("main", "binary"));
            }
            String input = cmd.at("/files/0/content").asString();
            executions++;
            String output = input.startsWith("5 3") ? (compiles < 5 ? "2" : "1") : input.startsWith("0") ? "-1" : "0";
            return new GoJudgeResult("Accepted", 0, 10L, 1024L, 10L, Map.of("stdout", output), Map.of());
        }
        public void deleteCachedFile(String id) { deletions++; }
    }

    @Test void rejectsFourRoundsThenGeneratesFreshCandidateAndRetestsEveryCase() throws Exception {
        var ai = mock(AiRuntime.class);
        when(ai.reviewExercise(anyString(),anyMap())).thenReturn(new AiRuntime.ExerciseReview(false,""));
        var prompts = new ArrayList<Map<String,?>>();
        when(ai.generateExercise(anyString(), anyMap())).thenAnswer(call -> {
            prompts.add(call.getArgument(1));
            var proposed = (tools.jackson.databind.node.ObjectNode) candidate(FIRST_MATCH);
            if (prompts.size() > 4) {
                proposed.put("title", "首次达到限额的日期");
                proposed.put("statement", "给出每天的预约记录，求第一次达到规定限额的日期。");
            }
            return proposed;
        });
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        var generator = new ExerciseGenerator(ai, judge, 2);
        var captured = new ArrayList<JsonNode>();
        var accepted = generator.generate("查找", "重复元素", CompileLanguage.C17, ExerciseDifficulty.BASIC, List.of(), (message, json) -> {
            if (message.endsWith("校验中")) captured.add(json.deepCopy());
        }, candidate -> true);
        assertEquals(5, captured.size());
        assertEquals(5, transport.compiles);
        assertEquals(15, transport.executions);
        assertEquals(5, transport.deletions);
        for (int i = 1; i <= 3; i++) {
            assertEquals(captured.get(i-1), prompts.get(i).get("previousCandidate"));
            var failure = JSON.valueToTree(prompts.get(i).get("verificationFeedback")).at("/failedCases/0");
            assertEquals("1", failure.path("expectedOutput").asString());
            assertEquals("2", failure.path("actualOutputPrefix").asString());
        }
        assertEquals("重复元素", prompts.get(4).get("dimension"));
        assertFalse(prompts.get(4).containsKey("previousCandidate"));
        assertFalse(prompts.get(4).containsKey("verificationFeedback"));
        var saved = accepted.draft();
        assertEquals(1, saved.samples().size());
        assertEquals(List.of(PrivateTestCase.Visibility.PUBLIC, PrivateTestCase.Visibility.HIDDEN, PrivateTestCase.Visibility.HIDDEN),
                saved.testCases().stream().map(PrivateTestCase::visibility).toList());
        assertEquals(0, saved.maxScore().compareTo(saved.testCases().stream().map(PrivateTestCase::score).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    @Test void invalidModelMaterialsNeverReachTheJudgeAndStopAtCandidateBudget() throws Exception {
        var ai = mock(AiRuntime.class);
        when(ai.generateExercise(anyString(), anyMap())).thenReturn(JSON.readTree("{}"));
        var judge = mock(JudgeRuntime.class);
        var generator = new ExerciseGenerator(ai, judge, 2);
        assertThrows(ExerciseGenerator.CandidatesExhausted.class, () ->
                generator.generate("查找", "边界", CompileLanguage.CPP17, ExerciseDifficulty.BASIC, List.of(), (m,j) -> {}, c -> true));
        verify(ai,times(8)).generateExercise(anyString(), anyMap());
        verifyNoInteractions(judge);
    }

    @Test void discardsDuplicatesWithoutCompilingOrSaving() throws Exception {
        var ai = mock(AiRuntime.class);
        var judge = mock(JudgeRuntime.class);
        var existing = new QuestionOutline("第一次出现的位置", "在给定数组查找目标。");
        when(ai.generateExercise(anyString(), anyMap())).thenAnswer(call -> {
            Map<String,?> input = call.getArgument(1);
            var previews = JSON.valueToTree(input.get("existingTitles"));
            assertEquals(existing.title(), previews.get(0).asString());
            assertFalse(input.containsKey("existingQuestions"));
            assertFalse(input.containsKey("previousCandidate"));
            return candidate(FIRST_MATCH);
        });
        var generator = new ExerciseGenerator(ai,judge,2);
        assertThrows(ExerciseGenerator.RepeatedExercise.class, () ->
                generator.generate("数组", "查找", CompileLanguage.C17, ExerciseDifficulty.BASIC, List.of(existing), (s,j) -> {}, c -> fail()));
        verify(ai,times(2)).generateExercise(anyString(),anyMap());
        verifyNoInteractions(judge);
    }

    @Test void retriesWithADifferentDesignWhenSemanticReviewRejectsARewordedTask() throws Exception {
        var ai = mock(AiRuntime.class);
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        transport.compiles = 4;
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        var first = (tools.jackson.databind.node.ObjectNode) candidate(FIRST_MATCH);
        first.put("title","未达标的有几人"); first.put("statement","计算没到及格线的总人数，然后找出最低分。");
        var calls = new ArrayList<Map<String,?>>();
        when(ai.generateExercise(anyString(),anyMap())).thenAnswer(call -> {
            calls.add(call.getArgument(1));
            return calls.size() == 1 ? first : candidate(FIRST_MATCH);
        });
        when(ai.reviewExercise(anyString(),anyMap())).thenReturn(new AiRuntime.ExerciseReview(true,"计数并取极值"),
                new AiRuntime.ExerciseReview(false,""));
        var recent = List.of(new QuestionOutline("合格成绩", "数一数及格的同学，再输出最高成绩。"));
        var result = new ExerciseGenerator(ai,judge,2).generate("循环","判断",CompileLanguage.C17, ExerciseDifficulty.BASIC,recent,(s,j)->{},c->true);
        assertEquals("第一次出现的位置",result.draft().title());
        assertNotEquals(calls.get(0).get("designAngle"),calls.get(1).get("designAngle"));
        assertTrue(calls.get(1).get("discardedDesign").toString().contains("计数并取极值"));
        assertTrue(JSON.valueToTree(calls.get(1).get("existingTitles")).toString().contains("未达标的有几人"));
        assertEquals(5,transport.compiles);
    }

    @Test void asksForAnEditorialRevisionBeforeJudgingAndKeepsPrivateDataOutOfReview() throws Exception {
        var ai = mock(AiRuntime.class);
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        transport.compiles = 4;
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        var prompts = new ArrayList<Map<String,?>>();
        when(ai.generateExercise(anyString(),anyMap())).thenAnswer(call -> {
            prompts.add(call.getArgument(1));
            var question = (tools.jackson.databind.node.ObjectNode) candidate(FIRST_MATCH);
            if (prompts.size() == 1) question.put("title","统计首次下标的个数");
            return question;
        });
        var reviews = new ArrayList<Map<String,?>>();
        when(ai.reviewExercise(anyString(),anyMap())).thenAnswer(call -> {
            reviews.add(call.getArgument(1));
            return new AiRuntime.ExerciseReview(false,reviews.size() == 1 ? "题目求的是位置，请去掉标题中的“统计个数”。" : "");
        });
        var result = new ExerciseGenerator(ai,judge,2).generate("查找","下标",CompileLanguage.C17, ExerciseDifficulty.BASIC,List.of(),(s,j)->{},c->true);
        assertEquals("第一次出现的位置",result.draft().title());
        assertTrue(prompts.get(1).get("verificationFeedback").toString().contains("位置"));
        assertEquals(2,reviews.size());
        String review = JSON.valueToTree(reviews.getFirst()).toString();
        assertFalse(review.contains("referenceAnswer"));
        assertFalse(review.contains("hiddenCases"));
        assertEquals(5,transport.compiles);
    }

    @Test void missingControlStructureIsCorrectedBeforeReviewOrCompilation() throws Exception {
        var ai = mock(AiRuntime.class);
        var prompts = new ArrayList<Map<String,?>>();
        var corrected = FIRST_MATCH.replace("if (a[i] == key) {", "switch (a[i] == key) { case 1:");
        when(ai.generateExercise(anyString(),anyMap())).thenAnswer(call -> {
            prompts.add(call.getArgument(1));
            return candidate(prompts.size() == 1 ? FIRST_MATCH : corrected);
        });
        when(ai.reviewExercise(anyString(),anyMap())).thenAnswer(call -> {
            String instruction = call.getArgument(0);
            assertTrue(instruction.contains("JSON"));
            Map<String,?> data = call.getArgument(1);
            var target = JSON.valueToTree(data.get("target"));
            assertEquals("循环与选择",target.path("chapter").asString());
            assertEquals("case方式",target.path("dimension").asString());
            assertEquals("CPP17",target.path("language").asString());
            assertEquals(ExerciseDifficulty.STANDARD.guidance,target.path("difficulty").asString());
            return new AiRuntime.ExerciseReview(false,"");
        });
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        transport.compiles = 4;
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        new ExerciseGenerator(ai,judge,2).generate("循环与选择","case方式",CompileLanguage.CPP17,
                ExerciseDifficulty.STANDARD,List.of(),(s,j)->{},c->true);
        assertEquals(2,prompts.size());
        assertTrue(prompts.get(1).get("verificationFeedback").toString().contains("switch"));
        verify(ai,times(1)).reviewExercise(anyString(),anyMap());
        assertEquals(5,transport.compiles);
    }

    @Test void wordingOnlyChangesNeedOneGenerationAndStillCheckEveryCase() throws Exception {
        var ai = mock(AiRuntime.class);
        when(ai.generateExercise(anyString(),anyMap())).thenReturn(candidate(FIRST_MATCH));
        when(ai.reviewExercise(anyString(),anyMap())).thenReturn(new AiRuntime.ExerciseReview(false,"",
                Map.of("title","查找首次出现的位置","statement","给出一个数组和一个目标值，输出目标值首次出现的下标。")));
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        transport.compiles = 4;
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        when(ai.confirmExerciseWording(anyMap())).thenAnswer(call -> {
            Map<String,?> comparison = call.getArgument(0);
            String material = JSON.valueToTree(comparison).toString();
            assertFalse(material.contains("referenceAnswer"));
            assertFalse(material.contains("hiddenCases"));
            return true;
        });
        var result = new ExerciseGenerator(ai,judge,2).generate("查找","下标",CompileLanguage.C17,
                ExerciseDifficulty.BASIC,List.of(),(s,j)->{},c->true);
        assertEquals("查找首次出现的位置",result.draft().title());
        assertTrue(result.draft().statement().contains("给出"));
        assertEquals(FIRST_MATCH,result.draft().referenceAnswer());
        assertEquals(3,transport.executions);
        verify(ai,times(1)).generateExercise(anyString(),anyMap());
    }

    @Test void wordingThatChangesTheTaskMustGoBackToTheAuthor() throws Exception {
        var ai = mock(AiRuntime.class);
        var prompts = new ArrayList<Map<String,?>>();
        when(ai.generateExercise(anyString(),anyMap())).thenAnswer(call -> {
            prompts.add(call.getArgument(1));
            return candidate(FIRST_MATCH);
        });
        when(ai.reviewExercise(anyString(),anyMap())).thenReturn(
                new AiRuntime.ExerciseReview(false,"", Map.of("statement","输出最后一次出现的下标。")),
                new AiRuntime.ExerciseReview(false,""));
        var judge = mock(JudgeRuntime.class);
        var transport = new SimulatedJudge();
        transport.compiles = 4;
        when(judge.engine()).thenReturn(new JudgeEngine(transport));
        var accepted = new ExerciseGenerator(ai,judge,2).generate("查找","下标",CompileLanguage.C17,
                ExerciseDifficulty.BASIC,List.of(),(s,j)->{},c->true);
        assertTrue(accepted.draft().statement().contains("首次"));
        assertTrue(prompts.get(1).get("verificationFeedback").toString().contains("最后一次"));
        verify(ai,times(1)).confirmExerciseWording(anyMap());
        assertEquals(3,transport.executions);
    }

    @Test void normalizesChineseTitlesAndDistinguishesDifferentTasks() {
        var first = new QuestionOutline("区间内3的倍数计数", "给定两个整数 a 和 b，请统计闭区间里所有能被 3 整除的整数个数。");
        assertTrue(first.repeats(new QuestionOutline("区间内 ３ 的倍数计数！", "另一种叙述")));
        assertTrue(first.repeats(new QuestionOutline("找出五的倍数", "给定两个整数 a 和 b，请统计闭区间里所有能被 5 整除的整数个数。")));
        assertFalse(first.repeats(new QuestionOutline("第一次低于零的日期", "按顺序读入每天的气温，输出第一次降到零度以下的是第几天。")));
    }

    @Test void doesNotRepairProviderOrInfrastructureFailures() throws Exception {
        var ai = mock(AiRuntime.class);
        when(ai.generateExercise(anyString(), anyMap())).thenThrow(new AiProvider.ProviderException(AiProvider.Failure.TIMEOUT));
        var generator = new ExerciseGenerator(ai, mock(JudgeRuntime.class), 2);
        assertEquals(AiProvider.Failure.TIMEOUT, assertThrows(AiProvider.ProviderException.class,
                () -> generator.generate("查找", "边界", CompileLanguage.C17, ExerciseDifficulty.BASIC, List.of(), (m,j) -> {}, c -> true)).failure());
        verify(ai,times(1)).generateExercise(anyString(), anyMap());
    }
}
