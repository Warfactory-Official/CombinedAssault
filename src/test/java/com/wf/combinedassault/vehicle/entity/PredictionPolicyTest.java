package com.wf.combinedassault.vehicle.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PredictionPolicyTest {
    private static final PredictionPolicy.Facts OK = new PredictionPolicy.Facts(true, true, true, false, false, false,
            false, false, false, true, false);

    @Test
    void freeDriverPredicts() {
        assertTrue(PredictionPolicy.eligible(OK));
    }

    @Test
    void eachBlockerRefuses() {
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(false, true, true, false, false, false, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, false, true, false, false, false, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, false, false, false, false, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, true, false, false, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, false, true, false, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, false, false, true, false, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, false, false, false, true, false, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, false, false, false, false, true, false, true, false)));
        assertFalse(PredictionPolicy.eligible(new PredictionPolicy.Facts(true, true, true, false, false, false, false, false, true, true, false)));
    }

    @Test
    void worldFactsRefuse() {
        assertFalse(PredictionPolicy.eligible(OK.withWorld(false, false)));
        assertFalse(PredictionPolicy.eligible(OK.withWorld(true, true)));
        assertTrue(PredictionPolicy.eligible(OK.withWorld(true, false)));
    }
}
