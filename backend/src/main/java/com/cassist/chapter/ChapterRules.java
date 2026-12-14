package com.cassist.chapter;

import com.cassist.common.BusinessException;
import com.cassist.identity.AccessPolicy;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class ChapterRules {
    public record Policy(String timingStart, String timingEnd, String timingMode, String crossSession,
            @JsonProperty(required=true) int resultWeight, @JsonProperty(required=true) int speedWeight,
            @JsonProperty(required=true) int guidanceWeight, @JsonProperty(required=true) int targetMinutes,
            @JsonProperty(required=true) int guidanceLimit, @JsonProperty(required=true) double helpMultiplier,
            @JsonProperty(required=true) double recencyPower, String repeatPolicy, List<Double> recencyWeights) {
        public Policy(String start, String end, String mode, String sessions, int result, int speed, int guidance,
                      int minutes, int limit, double help, double power, String repeat) {
            this(start, end, mode, sessions, result, speed, guidance, minutes, limit, help, power, repeat, null);
        }
        double weightAt(int position) {
            return recencyWeights == null ? Math.pow(position, recencyPower) : recencyWeights.get(position - 1);
        }
    }

    static final Policy DEFAULT = new Policy("OPEN", "SUBMIT", "ACTIVE", "SUM", 80, 10, 10, 20, 6, .35, 1, "LATEST");
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ChapterRules(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Policy current(String chapterId) {
        if (chapterId == null) {
            String legacy = jdbc.queryForObject("SELECT policy_json FROM chapter_scoring WHERE id=1", String.class);
            return decode(legacy);
        }
        var rows = jdbc.queryForList("SELECT scoring_json FROM teaching_chapter WHERE id=?", String.class, chapterId);
        if (rows.isEmpty()) AccessPolicy.notFound();
        return decode(rows.getFirst());
    }

    private Policy decode(String json) { return json == null ? DEFAULT : mapper.readValue(json, Policy.class); }

    public Policy forAdmin(Actor actor, String chapterId) {
        requireAdmin(actor);
        return current(chapterId);
    }

    public Policy save(Actor actor, String chapterId, Policy policy) {
        requireAdmin(actor);
        validate(policy);
        if (jdbc.update("UPDATE teaching_chapter SET scoring_json=? WHERE id=?", mapper.writeValueAsString(policy), chapterId) == 0)
            return forAdmin(actor, chapterId);
        return policy;
    }

    public record Preset(String id, String name, Policy policy) {}
    public record PresetInput(String name, Policy policy) {}

    public List<Preset> presets(Actor actor) {
        requireAdmin(actor);
        return jdbc.query("SELECT id,name,policy_json FROM scoring_preset ORDER BY name,id",
                (r,n) -> new Preset(r.getString(1), r.getString(2), decode(r.getString(3))));
    }

    public Preset createPreset(Actor actor, PresetInput input) {
        requireAdmin(actor);
        if (input == null || input.name() == null || input.name().isBlank() || input.name().strip().length() > 100)
            throw invalid("预设名称须为 1 至 100 个字符");
        validate(input.policy());
        var preset = new Preset(java.util.UUID.randomUUID().toString(), input.name().strip(), input.policy());
        try {
            jdbc.update("INSERT INTO scoring_preset(id,name,policy_json) VALUES(?,?,?)",
                    preset.id(), preset.name(), mapper.writeValueAsString(preset.policy()));
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new BusinessException(HttpStatus.CONFLICT, "PRESET_NAME_EXISTS", "已有同名预设，请使用其他名称");
        }
        return preset;
    }

    private static void requireAdmin(Actor actor) {
        if (actor.role() != Role.ADMIN) AccessPolicy.forbidden();
    }

    static void validate(Policy p) {
        if (p == null) throw invalid("请填写评分参数");
        if (!oneOf(p.timingStart(), "OPEN", "EDIT") || !oneOf(p.timingEnd(), "SUBMIT", "ACCEPTED")
                || !oneOf(p.timingMode(), "ACTIVE", "ELAPSED") || !oneOf(p.crossSession(), "SUM", "LATEST")
                || !oneOf(p.repeatPolicy(), "LATEST", "BEST", "FIRST")) throw invalid("请选择有效的计时和重复提交规则");
        if (!weight(p.resultWeight()) || !weight(p.speedWeight()) || !weight(p.guidanceWeight())
                || p.resultWeight() + p.speedWeight() + p.guidanceWeight() != 100) throw invalid("三项评分权重之和须为 100");
        if (p.targetMinutes() < 1 || p.targetMinutes() > 10080 || p.guidanceLimit() < 1 || p.guidanceLimit() > 1000)
            throw invalid("参考用时须为 1 至 10080 分钟，指导次数基准须为 1 至 1000");
        if (!(p.helpMultiplier() >= 0 && p.helpMultiplier() < 1) || !(p.recencyPower() > 0 && p.recencyPower() <= 8))
            throw invalid("求助后保留比例须在 0 至 1 之间（不含 1），近期权重指数须大于 0 且不超过 8");
        if (p.recencyWeights() != null) {
            if (p.recencyWeights().size() != 20) throw invalid("自定义权重须填写 20 项");
            double last = 0;
            for (Double w : p.recencyWeights()) {
                if (w == null || !(w > last && w <= 1_000_000)) throw invalid("各题权重须为严格递增的正数，且不超过 1000000");
                last = w;
            }
        }
    }

    private static boolean weight(int value) { return value >= 0 && value <= 100; }
    private static boolean oneOf(String value, String... options) { return value != null && Set.of(options).contains(value); }
    private static BusinessException invalid(String message) { return new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SCORING", message); }
}
