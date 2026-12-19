package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules.*;

class VolleyPracticeRulesTest {
    @Test void taskAndVenueAreRequired() {
        assertTrue(eligible(true,false,false,true,false));
        assertFalse(eligible(false,false,false,true,false));
        assertFalse(eligible(true,false,false,false,false));
    }

    @Test void seatsMatchesAndRecallWin() {
        assertFalse(eligible(true,true,false,true,false));
        assertFalse(eligible(true,false,true,true,false));
        assertFalse(eligible(true,false,false,true,true));
    }

    @Test void oneReceiverEvenOnTiesAndAfterBlock() {
        assertTrue(receives(1,2,4,1,false,false,false));
        assertFalse(receives(4,1,1,2,false,false,false));
        assertTrue(receives(1,1,1,2,false,false,false));
        assertFalse(receives(1,2,1,1,false,false,false));
        assertFalse(receives(1,1,4,2,true,false,false));
        assertTrue(receives(4,2,1,1,false,true,false));
        assertTrue(receives(1,1,4,2,true,false,true));
    }

    @Test void restThenRelease() {
        assertTrue(retain(true,true,false,REST));
        assertFalse(retain(true,true,false,IDLE));
        assertFalse(retain(false,true,false,0));
        assertFalse(retain(true,false,false,0));
        assertFalse(retain(true,true,true,0));
    }
}
