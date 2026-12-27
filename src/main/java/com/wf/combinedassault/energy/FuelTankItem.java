package com.wf.combinedassault.energy;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.item.VehicleItem;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.templates.FluidHandlerItemStack;

import java.util.List;

/** Fuel can: portable fluid storage, any fluid, one type at a time ({@link EnergyContent#FLUID}). Creative players do not drain it ({@link FillPort}) and pour at once; else {@link FuelPour}. */
public class FuelTankItem extends VehicleItem {

    public static final int CAPACITY_MB = 20_000;

    public FuelTankItem(Properties properties) {
        super(properties);
    }

    public static ItemStack filled(Item can, Fluid fluid, int amount) {
        ItemStack stack = new ItemStack(can);
        stack.set(EnergyContent.FLUID, SimpleFluidContent.copyOf(new FluidStack(fluid, amount)));
        return stack;
    }

    public static FluidStack contents(ItemStack stack) {
        return stack.getOrDefault(EnergyContent.FLUID, SimpleFluidContent.EMPTY).copy();
    }

    @Override
    public InteractionResult interactEntity(ItemStack stack, Player player, Entity target, InteractionHand hand) {
        if (!player.level().isClientSide && hand == InteractionHand.MAIN_HAND && target instanceof AbstractVehicle vehicle) {
            boolean instant = player.getAbilities().instabuild || vehicle.isElectric();
            if (instant ? VehicleRefuelInteraction.handle(vehicle, player, hand, stack) : FuelPour.start(vehicle, player, hand, stack)) {
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (!level.isClientSide) {
            FuelPour.tick(user, stack, getUseDuration(stack, user) - remaining);
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remaining) {
        if (!user.level().isClientSide) {
            FuelPour.stop(user, getUseDuration(stack, user) - remaining);
        }
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (selected && !level.isClientSide && entity instanceof LivingEntity user) {
            FuelPour.held(user);
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return !contents(stack).isEmpty();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Mth.clamp(Math.round(13f * contents(stack).getAmount() / CAPACITY_MB), 1, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xE0A020;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FluidStack held = contents(stack);
        tooltip.add(held.isEmpty()
                ? Component.translatable("tooltip.combinedassault.can.empty", CAPACITY_MB)
                : Component.translatable("tooltip.combinedassault.can.filled", held.getHoverName(), held.getAmount(), CAPACITY_MB));
    }

    public static class FuelTankFluidHandler extends FluidHandlerItemStack {

        public FuelTankFluidHandler(ItemStack container) {
            super(EnergyContent.FLUID, container, CAPACITY_MB);
        }
    }

}
