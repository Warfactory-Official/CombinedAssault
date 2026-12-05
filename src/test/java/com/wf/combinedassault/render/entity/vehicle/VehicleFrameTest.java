package com.wf.combinedassault.render.entity.vehicle;

import com.wf.combinedassault.render.model.VehicleRenderState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VehicleFrameTest {

    @Test
    void onlyNodesNoLongerHiddenAreRevealed() {
        assertEquals(List.of("a"), VehicleFrame.revealed(List.of("a", "b"), List.of("b", "c")));
        assertEquals(List.of(), VehicleFrame.revealed(List.of(), List.of("a")));
    }

    @Test
    void aFrameIsPreparedOncePerTickPartialAndView() {
        VehicleRenderState state = new VehicleRenderState();
        assertFalse(state.prepared(5, 0.25F, false));
        assertTrue(state.prepared(5, 0.25F, false));
        assertFalse(state.prepared(5, 0.5F, false));
        assertFalse(state.prepared(5, 0.5F, true));
        assertFalse(state.prepared(6, 0.5F, true));
    }
}
