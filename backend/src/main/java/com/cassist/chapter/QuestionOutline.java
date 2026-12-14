package com.cassist.chapter;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Only student-visible text is used for comparison and for prompting the model. */
record QuestionOutline(String title, String statement) {
    private static final Pattern SPACING = Pattern.compile("[^\\p{L}\\p{N}+*/%<>=−-]+");
    private static final Pattern DIGITS = Pattern.compile("\\p{N}+");
    private static String normalized(String text) {
        return SPACING.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)).replaceAll("");
    }

    Map<String,String> preview() {
        return Map.of("title", title, "statement", statement.substring(0, statement.offsetByCodePoints(0,
                Math.min(360, statement.codePointCount(0, statement.length())))));
    }

    boolean repeats(QuestionOutline other) {
        String name = normalized(title), previousName = normalized(other.title);
        if (!name.isEmpty() && name.equals(previousName)) return true;
        String body = normalized(statement), previousBody = normalized(other.statement);
        if (body.isEmpty() || previousBody.isEmpty()) return false;
        if (body.equals(previousBody)) return true;
        // A changed constant and a few words are common disguises for the same classroom exercise.
        body = DIGITS.matcher(body).replaceAll("#");
        previousBody = DIGITS.matcher(previousBody).replaceAll("#");
        if (body.equals(previousBody)) return true;
        if (Math.min(body.length(), previousBody.length()) < 18) return false;
        boolean sameTitlePattern = name.length() >= 5 && DIGITS.matcher(name).replaceAll("#")
                .equals(DIGITS.matcher(previousName).replaceAll("#"));
        Set<String> left = trigrams(body), right = trigrams(previousBody);
        int common = 0;
        for (String part : left) if (right.contains(part)) common++;
        return 2.0 * common / (left.size() + right.size()) >= (sameTitlePattern ? .55 : .78);
    }

    private static Set<String> trigrams(String text) {
        Set<String> chunks = new HashSet<>();
        for (int i=0; i+3<=text.length(); i++) chunks.add(text.substring(i,i+3));
        return chunks;
    }
}
