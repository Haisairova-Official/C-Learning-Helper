package com.cassist.chapter;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ControlFlowFocusTest {
    @Test void recognizesOnlyExplicitRequirements() {
        assertEquals(ControlFlowFocus.FOR, ControlFlowFocus.fromDimension("使用 for 循环"));
        assertEquals(ControlFlowFocus.WHILE, ControlFlowFocus.fromDimension("while循环"));
        assertEquals(ControlFlowFocus.SWITCH, ControlFlowFocus.fromDimension("Case 方式"));
        assertEquals(ControlFlowFocus.SWITCH, ControlFlowFocus.fromDimension("switch／case"));
        assertEquals(ControlFlowFocus.IF, ControlFlowFocus.fromDimension("if分支语句"));
        assertNull(ControlFlowFocus.fromDimension("不要使用for循环"));
        assertNull(ControlFlowFocus.fromDimension("for 或 while"));
    }

    @Test void excludesCommentsLiteralsDirectivesAndUnrelatedIdentifiers() {
        assertFalse(ControlFlowFocus.FOR.appearsIn("""
                #define LABEL "for("
                // for (;;) {}
                /* for (i) */
                tag = R"topic( for (;;) {"x"} )topic";
                before(x);
                """));
        assertTrue(ControlFlowFocus.FOR.appearsIn("for /* count */ (int i=0; i<n; ++i) {}"));
        assertFalse(ControlFlowFocus.SWITCH.appearsIn("switch (n) { default: puts(\"case 2:\"); }"));
        assertTrue(ControlFlowFocus.SWITCH.appearsIn("switch (n) { case 2: return 1; }"));
        assertFalse(ControlFlowFocus.IF.appearsIn("ifconstexpr(ready);"));
        String repeatedChoices = "for (int i=0;i<7;i++) switch(i) { case 2: break; }";
        assertFalse(ControlFlowFocus.SWITCH.fits(repeatedChoices,ExerciseDifficulty.BASIC));
        assertTrue(ControlFlowFocus.SWITCH.fits(repeatedChoices,ExerciseDifficulty.STANDARD));
        assertTrue(ControlFlowFocus.IF.appearsIn("if constexpr (ready) { action(); }"));
    }
}
