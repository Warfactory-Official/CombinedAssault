package com.wf.combinedassault.vehicle.remote;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.RemoteInfo;

/** Filled by the system that implements remote operation; empty while it is off. */
public final class RemoteRoles {

    @FunctionalInterface
    public interface Factory {
        RemoteRole create(AbstractVehicle vehicle, RemoteInfo info);
    }

    private static Factory factory;

    private RemoteRoles() {
    }

    public static void register(Factory factory) {
        if (RemoteRoles.factory != null) {
            throw new IllegalStateException("remote role factory already registered");
        }
        RemoteRoles.factory = factory;
    }

    public static RemoteRole create(AbstractVehicle vehicle, RemoteInfo info) {
        if (factory == null) {
            throw new IllegalStateException(vehicle.getVehicleId() + ": remote role needs the uav system");
        }
        return factory.create(vehicle, info);
    }
}
