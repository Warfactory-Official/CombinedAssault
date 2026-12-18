package com.wf.combinedassault.ballistics.component;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;

/** Broken ({@link ComponentState#BROKEN}) vs declared units and pools per {@link ComponentKind}. */
public final class ComponentLoss {

    private final int[] declared = new int[ComponentKind.values().length];
    private final int[] broken = new int[declared.length];

    private ComponentLoss() {
    }

    public static ComponentLoss of(AbstractVehicle vehicle) {
        ComponentLoss loss = new ComponentLoss();
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            loss.add(ComponentDamage.kind(part), ComponentDamage.state(part));
        }
        HullComponents pools = vehicle.hullComponents();
        for (int i = 0, size = pools.size(); i < size; i++) {
            loss.add(pools.kind(i), pools.state(i));
        }
        return loss;
    }

    private void add(ComponentKind kind, ComponentState state) {
        declared[kind.ordinal()]++;
        if (!state.isWorking()) {
            broken[kind.ordinal()]++;
        }
    }

    public boolean has(ComponentKind... kinds) {
        return sum(declared, kinds) > 0;
    }

    public boolean anyBroken(ComponentKind... kinds) {
        return sum(broken, kinds) > 0;
    }

    /** Declared and none works. */
    public boolean allBroken(ComponentKind... kinds) {
        int total = sum(declared, kinds);
        return total > 0 && sum(broken, kinds) == total;
    }

    /** Declared and more than half broken. */
    public boolean mostBroken(ComponentKind... kinds) {
        int total = sum(declared, kinds);
        return total > 0 && sum(broken, kinds) * 2 > total;
    }

    private static int sum(int[] counts, ComponentKind[] kinds) {
        int out = 0;
        for (ComponentKind kind : kinds) {
            out += counts[kind.ordinal()];
        }
        return out;
    }
}
