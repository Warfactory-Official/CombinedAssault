package com.wf.combinedassault.rail.car;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Fuel in a locomotive's hold and water in its tank. */
final class Bunker implements Boiler.Feed {

    private final RailCar car;

    Bunker(RailCar car) {
        this.car = car;
    }

    private IFluidHandler tank() {
        return car.cargoTank();
    }

    private static int burns(ItemStack stack) {
        return stack.isEmpty() || stack.hasCraftingRemainingItem() ? 0 : stack.getBurnTime(null);
    }

    /** Furnace ticks on board. */
    int fuelLeft() {
        long ticks = 0;
        for (int i = 0; i < car.getContainerSize(); i++) {
            ItemStack stack = car.getItem(i);
            ticks += (long) burns(stack) * stack.getCount();
        }
        return (int) Math.min(Integer.MAX_VALUE, ticks);
    }

    int waterLeft() {
        return tank().getFluidInTank(0).getAmount();
    }

    @Override
    public int fuel() {
        for (int i = 0; i < car.getContainerSize(); i++) {
            int ticks = burns(car.getItem(i));
            if (ticks > 0) {
                car.removeItem(i, 1);
                return ticks;
            }
        }
        return 0;
    }

    @Override
    public boolean water(int mb) {
        return waterLeft() >= mb && tank().drain(mb, IFluidHandler.FluidAction.EXECUTE).getAmount() == mb;
    }
}
