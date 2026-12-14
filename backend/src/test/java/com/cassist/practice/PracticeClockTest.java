package com.cassist.practice;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.cassist.practice.PracticeClock.Event.*;
import static org.junit.jupiter.api.Assertions.*;

class PracticeClockTest {
    private static PracticeClock empty(int uses) {
        return new PracticeClock(null,null,null,null,0,0,0,Map.of(),uses,false);
    }

    @Test void bothLimitsAreStrictAndTimeComesOnlyFromTheServer() {
        for (int uses : new int[]{5,6}) {
            var clock=empty(uses);
            clock.pulse(OPEN,"tab",0,"OPEN");
            for (int i=1;i<=30;i++) clock.pulse(TICK,"tab",i*10_000,"OPEN");
            assertFalse(clock.eligible("ACTIVE","SUM"));
            clock.pulse(TICK,"tab",300_001,"OPEN");
            assertEquals(uses==6,clock.eligible("ACTIVE","SUM"));
        }
    }

    @Test void overlappingTabsAndRetriedEventsNeverDoubleCount() {
        var c=empty(0);
        c.pulse(OPEN,"a",0,"OPEN");
        c.pulse(OPEN,"b",10_000,"OPEN");
        c.pulse(PAUSE,"a",15_000,"OPEN");
        c.pulse(PAUSE,"a",15_000,"OPEN");
        c.pulse(TICK,"b",20_000,"OPEN");
        c.pulse(TICK,"b",20_000,"OPEN");
        c.pulse(PAUSE,"b",25_000,"OPEN");
        c.advance(70_000);
        assertEquals(25_000L,c.duration("ACTIVE","SUM"));
        assertEquals(70_000L,c.duration("ELAPSED","SUM"));
    }

    @Test void lostHeartbeatsExpireAndLatestStartsAnotherSession() {
        var c=empty(0);
        c.pulse(OPEN,"a",0,"OPEN");
        c.pulse(TICK,"a",100_000,"OPEN");
        c.pulse(TICK,"a",110_000,"OPEN");
        assertEquals(40_000L,c.duration("ACTIVE","SUM"));
        assertEquals(10_000L,c.duration("ACTIVE","LATEST"));
        assertEquals(110_000L,c.duration("ELAPSED","SUM"));
        assertEquals(10_000L,c.duration("ELAPSED","LATEST"));
    }

    @Test void editOnlyClockStartsOnAnEditAndStopsUntilAnotherWritingSession() {
        var c=empty(0);
        c.pulse(OPEN,"a",0,"EDIT");
        c.pulse(TICK,"a",10_000,"EDIT");
        assertNull(c.duration("ACTIVE","SUM"));
        c.pulse(EDIT,"a",20_000,"EDIT");
        c.advance(25_000);
        c.submit("one","SUBMIT");
        c.pulse(TICK,"a",100_000,"EDIT");
        assertEquals(5_000L,c.duration("ELAPSED","SUM"));
        c.pulse(EDIT,"a",110_000,"EDIT");
        c.pulse(TICK,"a",120_000,"EDIT");
        assertEquals(15_000L,c.duration("ELAPSED","SUM"));
        assertEquals(10_000L,c.duration("ACTIVE","LATEST"));
        c.pulse(TICK,"a",119_000,"EDIT");
        assertEquals(15_000L,c.duration("ACTIVE","SUM"));
    }

    @Test void acceptedEndsAtSubmissionAndDoesNotBillQueueTime() {
        var c=empty(6);
        c.pulse(OPEN,"a",0,"OPEN");
        c.advance(10_000);
        c.submit("one","ACCEPTED");
        c.pulse(TICK,"a",25_000,"OPEN");
        assertEquals(10_000L,c.duration("ACTIVE","SUM"));
        assertTrue(c.finish("one",true));
        assertEquals(10_000L,c.endedAt);
        c.pulse(TICK,"a",40_000,"OPEN");
        assertEquals(10_000L,c.duration("ELAPSED","LATEST"));
        c.pulse(EDIT,"a",45_000,"OPEN");
        c.advance(50_000);
        assertEquals(15_000L,c.duration("ACTIVE","SUM"));
    }

    @Test void lateAcceptanceNeverStopsNewEditingOrANewerSubmission() {
        var c=empty(0);
        c.pulse(EDIT,"a",0,"EDIT");
        c.advance(8_000);
        c.submit("older","ACCEPTED");
        c.pulse(EDIT,"a",10_000,"EDIT");
        assertFalse(c.finish("older",true));
        c.advance(20_000);
        c.submit("newer","ACCEPTED");
        assertFalse(c.finish("older",true));
        assertTrue(c.finish("newer",false));
        c.advance(22_000);
        assertEquals(22_000L,c.duration("ACTIVE","SUM"));
        assertNull(c.endedAt);
    }
}
