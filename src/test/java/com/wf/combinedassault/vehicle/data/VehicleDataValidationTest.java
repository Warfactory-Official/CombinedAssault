package com.wf.combinedassault.vehicle.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VehicleDataValidationTest {

    @Test
    void breachSecondsBelowOneFails() {
        BaseVehicleDataPojo pojo = new BaseVehicleDataPojo();
        pojo.breachSeconds = 0;
        assertThrows(IllegalArgumentException.class, () -> BaseVehicleData.validate(pojo));
    }

    @Test
    void unsetBreachSecondsPasses() {
        assertDoesNotThrow(() -> BaseVehicleData.validate(new BaseVehicleDataPojo()));
    }
}
