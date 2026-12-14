package com.cassist.chapter;

import com.cassist.judge.core.CompilationSource;
import com.cassist.judge.core.CompileLanguage;
import com.cassist.judge.core.JudgeEngine;
import com.cassist.judge.core.JudgeProblemMapper;
import com.cassist.judge.core.Verdict;
import com.cassist.problem.PrivateTestCase;
import com.cassist.problem.ProblemSnapshot;
import com.cassist.problem.Sample;
import com.cassist.problem.StudentProblemView;
import com.cassist.problem.TeacherProblemView;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** A candidate and its verification feedback are private until its immutable version passes. */
record ExerciseCandidate(TeacherProblemView draft) {
    Map<String, ?> publicText() {
        return Map.of("title", draft.title(), "statement", draft.statement(), "inputDescription", draft.inputDescription(),
                "outputDescription", draft.outputDescription(), "samples", draft.samples());
    }

    private static final int MAX_IO_BYTES = 8192;
    private static final BigDecimal POINTS = BigDecimal.valueOf(100);

    static ExerciseCandidate parse(JsonNode root, CompileLanguage language) {
        String title = text(root, "title", 300), statement = text(root, "statement", 16000);
        String input = text(root, "inputDescription", 4000), output = text(root, "outputDescription", 4000);
        String reference = text(root, "referenceAnswer", 32768);
        if (reference.getBytes(StandardCharsets.UTF_8).length > 65536) throw invalid("参考程序超过代码限制");
        var mode = switch (text(root, "comparisonMode", 10)) {
            case "EXACT" -> PrivateTestCase.ComparisonMode.EXACT;
            case "TOKENS" -> PrivateTestCase.ComparisonMode.TOKENS;
            default -> throw invalid("comparisonMode 须为 EXACT 或 TOKENS");
        };
        var examples = root.path("samples");
        var hidden = root.path("hiddenCases");
        if (!examples.isArray() || examples.isEmpty() || examples.size() > 4 ||
                !hidden.isArray() || hidden.isEmpty() || hidden.size() > 12)
            throw invalid("须提供 1 至 4 个公开样例和 1 至 12 个隐藏用例");

        var samples = new ArrayList<Sample>();
        var cases = new ArrayList<PrivateTestCase>();
        var inputs = new HashSet<String>();
        int total = examples.size() + hidden.size();
        for (JsonNode example : examples) {
            var test = toCase(example, PrivateTestCase.Visibility.PUBLIC, mode, cases.size(), total, inputs);
            samples.add(new Sample(test.input(), test.expectedOutput(), null));
            cases.add(test);
        }
        for (JsonNode test : hidden)
            cases.add(toCase(test, PrivateTestCase.Visibility.HIDDEN, mode, cases.size(), total, inputs));
        String publicText = String.join("\n", title, statement, input, output, samples.toString());
        String compactPublic = publicText.replaceAll("\\s+", "");
        if (compactPublic.contains(reference.replaceAll("\\s+", "")) || publicText.matches("(?s).*\\b(?:int|void)\\s+main\\s*\\([^)]*\\)\\s*\\{.*"))
            throw invalid("公开题面和样例中不得含参考程序");
        var view = new TeacherProblemView(null, null, title, statement, input, output, samples,
                1000L, 128L, 65536L, POINTS, reference, cases, "DRAFT", "PROGRAM", language.name(), "", "", "");
        return new ExerciseCandidate(view);
    }

    private static PrivateTestCase toCase(JsonNode node, PrivateTestCase.Visibility visibility,
                                          PrivateTestCase.ComparisonMode mode, int index, int total, Set<String> inputs) {
        String input = io(node, "input"), output = io(node, "output");
        if (!inputs.add(input)) throw invalid("每个样例与隐藏用例应使用不同输入");
        int cents = 10000 / total + (index < 10000 % total ? 1 : 0);
        return new PrivateTestCase(Integer.toString(index + 1), input, output, visibility, BigDecimal.valueOf(cents, 2), mode);
    }

    private static String io(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isString() || value.asString().getBytes(StandardCharsets.UTF_8).length > MAX_IO_BYTES)
            throw invalid("每个用例须提供 input 和 output 字符串，分别不超过 8 KiB");
        return value.asString();
    }

    private static String text(JsonNode node, String field, int limit) {
        var value = node.path(field);
        if (!value.isString() || value.asString().isBlank() || value.asString().length() > limit)
            throw invalid("缺少或过长的字段：" + field);
        return value.asString();
    }

    private static IllegalArgumentException invalid(String reason) { return new IllegalArgumentException(reason); }

    Object check(JudgeEngine engine) {
        var p = draft;
        var source = CompilationSource.program(p.referenceAnswer(), CompileLanguage.valueOf(p.language()));
        var publicView = new StudentProblemView("candidate", "candidate", p.title(), p.statement(), p.inputDescription(),
                p.outputDescription(), p.samples(), p.timeLimitMs(), p.memoryLimitMb(), p.codeLimitBytes(),
                p.maxScore(), p.problemType(), p.language(), "", "");
        var snapshot = new ProblemSnapshot(publicView, p.referenceAnswer(), p.testCases());
        var checked = engine.verifyReference(source, JudgeProblemMapper.fromAuthorized(snapshot, p.referenceAnswer()));
        var result = checked.outcome();
        if (result.systemError()) throw new IllegalStateException("REFERENCE_CHECK_UNAVAILABLE");
        if (result.verdict() == Verdict.ACCEPTED) return null;
        var failed = checked.failures().stream().limit(3).map(failure -> {
            var test = p.testCases().get(failure.caseIndex() - 1);
            return Map.of("input", test.input(), "expectedOutput", test.expectedOutput(),
                    "actualOutputPrefix", failure.actualOutput(), "verdict", failure.verdict().name());
        }).toList();
        return Map.of("verdict", result.verdict().name(), "compilerDiagnostic", result.compileMessage(), "failedCases", failed);
    }

    @Override public String toString() { return "ExerciseCandidate[private]"; }
}
