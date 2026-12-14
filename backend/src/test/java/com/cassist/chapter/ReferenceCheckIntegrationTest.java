package com.cassist.chapter;

import com.cassist.judge.core.CompileLanguage;
import com.cassist.judge.core.JudgeEngine;
import com.cassist.judge.http.HttpGoJudgeTransport;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="CASSIST_JUDGE_INTEGRATION", matches="true")
class ReferenceCheckIntegrationTest {
    @ParameterizedTest @EnumSource(CompileLanguage.class)
    void compilesAndChecksPublicAndPrivateExpectations(CompileLanguage language) {
        try (var transport = new HttpGoJudgeTransport(URI.create(System.getenv("JUDGE_BASE_URL")), System.getenv("JUDGE_TOKEN"), Duration.ofSeconds(35))) {
            assertTrue(transport.isReady());
            var engine = new JudgeEngine(transport);
            var good = ExerciseGeneratorTest.candidate(ExerciseGeneratorTest.FIRST_MATCH);
            assertNull(ExerciseCandidate.parse(good, language).check(engine));
            String wrong = ExerciseGeneratorTest.FIRST_MATCH.replace("printf(\"%d\", i)", "printf(\"%d\", i == 1 ? 2 : i)");
            var result = ExerciseCandidate.parse(ExerciseGeneratorTest.candidate(wrong), language).check(engine);
            var failure = JsonMapper.builder().build().valueToTree(result).at("/failedCases/0");
            assertEquals("1", failure.path("expectedOutput").asString());
            assertEquals("2", failure.path("actualOutputPrefix").asString());
            var compileError = ExerciseCandidate.parse(ExerciseGeneratorTest.candidate("int main(void) { error; }"), language).check(engine);
            assertEquals("COMPILATION_ERROR", JsonMapper.builder().build().valueToTree(compileError).path("verdict").asString());
        }
    }
}
