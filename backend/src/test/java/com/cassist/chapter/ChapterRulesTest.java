package com.cassist.chapter;

import com.cassist.common.BusinessException;
import com.cassist.identity.Actor;
import com.cassist.identity.Role;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChapterRulesTest {
    @Test void validatesWeightsAndTimingChoices() {
        assertDoesNotThrow(() -> ChapterRules.validate(ChapterRules.DEFAULT));
        assertThrows(BusinessException.class, () -> ChapterRules.validate(new ChapterRules.Policy(
                "EDIT","ACCEPTED","ACTIVE","SUM",90,10,10,20,6,.35,1,"LATEST")));
        assertThrows(BusinessException.class, () -> ChapterRules.validate(new ChapterRules.Policy(
                null,"ACCEPTED","ACTIVE","SUM",80,10,10,20,6,.35,1,"LATEST")));
        assertThrows(BusinessException.class, () -> ChapterRules.validate(new ChapterRules.Policy(
                "EDIT","ACCEPTED","ELAPSED","LATEST",80,10,10,20,6,.35,0,"FIRST")));
    }
    @Test void onlyAnAdministratorMayReadOrWritePrivateWeights() {
        var rules = new ChapterRules(null, null);
        for (var role : new Role[]{Role.STUDENT, Role.TEACHER}) {
            var actor = new Actor("actor",role);
            assertEquals(403, assertThrows(BusinessException.class, () -> rules.forAdmin(actor,"c")).status().value());
            assertEquals(403, assertThrows(BusinessException.class, () -> rules.save(actor, "c", ChapterRules.DEFAULT)).status().value());
        }
    }
}
