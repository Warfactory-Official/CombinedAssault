package com.wf.combinedassault.vehicle.remote;

import com.wf.combinedassault.uav.UavConfig;
import com.wf.wflib.recon.api.ContactClass;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RemoteRoleTest {

    @Test
    void mannedRoleIsInert() {
        RemoteRole manned = RemoteRole.MANNED;
        assertFalse(manned.operated());
        assertFalse(manned.linkLost());
        assertFalse(manned.engageable());
        assertNull(manned.drone());
        assertNull(manned.telemetry());
        assertNull(manned.side());
        assertNull(manned.save());
        assertEquals(ContactClass.VEHICLE, manned.interceptClass());
    }

    @Test
    void perVehicleRangeHonouredWhenEnabled() {
        UavConfig.Snapshot config = new UavConfig.Snapshot(true, 4000, 0, 25);
        assertEquals(1500, config.range(1500.0));
        assertEquals(4000, config.range(null));
        assertEquals(60, config.netKg(60.0));
    }

    @Test
    void togglingPerVehicleOffFallsBackToDefaults() {
        UavConfig.Snapshot config = new UavConfig.Snapshot(false, 4000, 0, 25);
        assertEquals(4000, config.range(1500.0));
        assertEquals(25, config.netKg(60.0));
    }

    @Test
    void capOverridesBothDefaultAndPerVehicleRange() {
        UavConfig.Snapshot honoured = new UavConfig.Snapshot(true, 4000, 2000, 25);
        assertEquals(2000, honoured.range(9000.0));
        assertEquals(1500, honoured.range(1500.0));
        assertEquals(2000, honoured.range(null));
        UavConfig.Snapshot ignored = new UavConfig.Snapshot(false, 4000, 2000, 25);
        assertEquals(2000, ignored.range(1500.0));
    }
}
