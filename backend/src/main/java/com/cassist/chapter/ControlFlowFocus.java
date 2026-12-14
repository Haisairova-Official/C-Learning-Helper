package com.cassist.chapter;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Checks the generated teaching example for a specifically named introductory control structure. */
enum ControlFlowFocus {
    FOR("for", "让学生用 for 循环处理已知次数、下标或步长的重复任务。"),
    WHILE("while", "让学生用 while 循环处理终止条件，例如读到结束标记或达到目标。"),
    IF("if", "让学生用 if 对实际业务条件作判断，不要只用于检查读取是否成功。"),
    SWITCH("switch", "用几个离散的值分别处理有意义的情况，让 switch 和 case 承担主要分支。");

    private static final Pattern FOCUS_NAME = Pattern.compile(
            "(?:使用|运用)?(for|while|if|case|switch(?:[/、-]?case)?)(?:循环|条件|选择|分支)?(?:方式|语句|结构|判断|用法|的使用)?");
    private static final Pattern NON_CODE = Pattern.compile(
            "/\\*.*?\\*/|//[^\\r\\n]*|(?m:^\\h*#[^\\r\\n]*)|"
            + "R\"([^\\s()\\\\\"]{0,16})\\(.*?\\)\\1\"|"
            + "\"(?:[^\\\\\"]++|\\\\.)*+\"|'(?:[^\\\\']++|\\\\.)*+'", Pattern.DOTALL);
    private static final Pattern CASE_LABEL = Pattern.compile("\\bcase\\b");
    private final String hint;
    private final Pattern keyword;

    ControlFlowFocus(String keyword, String hint) {
        String modifier = keyword.equals("if") ? "(?:\\s+constexpr)?" : "";
        this.keyword = Pattern.compile("\\b" + keyword + "\\b" + modifier + "\\s*\\(");
        this.hint = hint;
    }

    static ControlFlowFocus fromDimension(String dimension) {
        String name = Normalizer.normalize(dimension, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        var match = FOCUS_NAME.matcher(name);
        if (!match.matches()) return null;
        return switch (match.group(1)) {
            case "for" -> FOR;
            case "while" -> WHILE;
            case "if" -> IF;
            default -> SWITCH;
        };
    }

    String guidance(ExerciseDifficulty difficulty) {
        if (this == SWITCH && difficulty == ExerciseDifficulty.BASIC)
            return "给一个离散选项（如字符指令、操作码或单位），用 switch/case 直接决定输出或运算。" +
                    "只处理一次选择；避免先用范围判断分级，再人为加 switch，或分类后循环计数。";
        return hint;
    }

    boolean fits(String reference, ExerciseDifficulty difficulty) {
        if (!appearsIn(reference)) return false;
        return this != SWITCH || difficulty != ExerciseDifficulty.BASIC
                || !(FOR.appearsIn(reference) || WHILE.appearsIn(reference));
    }

    boolean appearsIn(String reference) {
        String code = reference.replace('\\' + "\r\n", "").replace('\\' + "\n", "");
        code = NON_CODE.matcher(code).replaceAll(" ");
        return keyword.matcher(code).find() && (this != SWITCH || CASE_LABEL.matcher(code).find());
    }
}
