package com.wf.combinedassault.vehicle.item;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.hud.tooltip.VehicleTooltips;
import com.wf.combinedassault.naval.ShipPlacement;
import com.wf.combinedassault.naval.data.ShipVehicleData;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.VehicleRenames;
import com.wf.combinedassault.render.item.VehicleSpawnItemRenderer;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

import static com.wf.combinedassault.vehicle.entity.ICustomVehicle.TAG_VEHICLE_ID;

public class VehicleSpawnItem extends Item {
    /** Picked-up vehicle's save data ({@code AbstractVehicle#addAdditionalSaveData}); applied on placement. */
    public static final String TAG_STATE = "VehicleState";

    public VehicleSpawnItem(Properties pProperties) {
        super(pProperties);
    }

    private static final Map<ResourceLocation, Supplier<? extends VehicleSpawnItem>> OWN = new ConcurrentHashMap<>();

    /** Vehicle {@code vehicleId} spawns from {@code item} (own model / renderer) instead of the shared item. */
    public static void register(ResourceLocation vehicleId, Supplier<? extends VehicleSpawnItem> item) {
        OWN.put(vehicleId, item);
    }

    public static ItemStack of(ResourceLocation vehicleId) {
        Supplier<? extends VehicleSpawnItem> own = OWN.get(vehicleId);
        if (own == null) {
            boolean carry = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicleId)
                    .map(data -> ((BaseVehicleData<?>) data).carries()).orElse(false);
            own = carry ? VehicleContent.EMPLACEMENT : VehicleContent.VEHICLE_SPAWN_ITEM;
        }
        return own.get().createInstance(vehicleId);
    }

    public ItemStack createInstance(ResourceLocation vehicleId) {
        ItemStack itemStack = new ItemStack(this);
        CompoundTag tag = itemStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(TAG_VEHICLE_ID, vehicleId.toString());
        itemStack.set(DataComponents.ITEM_NAME, Component.translatable(vehicleId.getNamespace() + "." + vehicleId.getPath()));
        itemStack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return itemStack;
    }

    @Override
    @SuppressWarnings("removal")
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {

            private VehicleSpawnItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                Minecraft minecraft = Minecraft.getInstance();
                if (renderer == null) {
                    renderer = new VehicleSpawnItemRenderer(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
                }
                return renderer;
            }

        });
    }

    /** {@code ITEM_NAME} absent (command-made stack): the vehicle's name. */
    @Override
    public Component getName(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        ResourceLocation id = Nbt.contains(tag, TAG_VEHICLE_ID) ? Ids.tryParse(Nbt.getString(tag, TAG_VEHICLE_ID)) : null;
        if (id == null) {
            return super.getName(stack);
        }
        id = VehicleRenames.resolve(id);
        return Component.translatable(id.getNamespace() + "." + id.getPath());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BaseVehicleData<?> data = vehicleData(stack);
        if (data != null) {
            VehicleTooltips.vehicle(data, tooltip);
        }
    }

    /** What a click would do with the ground / water ahead. */
    public enum Fate {
        PLACE,
        /** No block (or, for a ship, no water) within reach: {@link Aim#position} = end of the reach ray. */
        NO_TARGET,
        /** An entity stands between the player and the block hit. */
        BLOCKED
    }

    /** @param ship the water spot, non-null for a ship placed on water */
    public record Aim(Fate fate, Vec3 position, @Nullable ShipPlacement.Spot ship) {
    }

    /** The decision {@link #use} acts on; the placement ghost reads the same. Origin pose = {@code position}, player yaw, pitch 0. */
    public static Aim aim(Level level, Player player, BaseVehicleData<?> vehicleData) {
        if (vehicleData instanceof ShipVehicleData ship) {
            ShipPlacement.Spot spot = ShipPlacement.aim(level, player, ship, player.getYRot());
            if (spot != null) {
                return new Aim(Fate.PLACE, spot.pos(), spot);
            }
        }
        HitResult hitResult = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hitResult.getType() != HitResult.Type.BLOCK) {
            return new Aim(Fate.NO_TARGET, hitResult.getLocation(), null);
        }
        if (VectorUtil.hitEntity(player, player.getEyePosition(), hitResult.getLocation()) != null) {
            return new Aim(Fate.BLOCKED, hitResult.getLocation(), null);
        }
        return new Aim(Fate.PLACE, hitResult.getLocation(), null);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack itemStack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResultHolder.sidedSuccess(itemStack, true);
        }
        BaseVehicleData<?> vehicleData = vehicleData(itemStack);
        if (vehicleData == null) {
            return InteractionResultHolder.fail(itemStack);
        }
        Aim aim = aim(level, player, vehicleData);
        switch (aim.fate()) {
            case NO_TARGET -> {
                if (vehicleData instanceof ShipVehicleData) {
                    player.displayClientMessage(Component.translatable("ui.combinedassault.ship.no_water"), true);
                    return InteractionResultHolder.fail(itemStack);
                }
                return InteractionResultHolder.pass(itemStack);
            }
            case BLOCKED -> {
                return InteractionResultHolder.pass(itemStack);
            }
            default -> {
                if (!place(level, vehicleData, aim.position(), player.getYRot(), itemStack)) {
                    return InteractionResultHolder.fail(itemStack);
                }
                ShipPlacement.Spot spot = aim.ship();
                if (spot != null && spot.shallow()) {
                    player.displayClientMessage(Component.translatable("ui.combinedassault.ship.placed_shallow",
                            String.format(Locale.ROOT, "%.1f", spot.depth()),
                            String.format(Locale.ROOT, "%.1f", spot.needed())), true);
                }
                return InteractionResultHolder.sidedSuccess(itemStack, false);
            }
        }
    }

    /** Null without a vehicle id or a loaded def. */
    @Nullable
    public static BaseVehicleData<?> vehicleData(ItemStack itemStack) {
        CompoundTag tag = itemStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!Nbt.contains(tag, TAG_VEHICLE_ID)) {
            return null;
        }
        ResourceLocation vehicleId = CombinedAssault.resourceLocation(Nbt.getString(tag, TAG_VEHICLE_ID));
        Optional<BaseVehicleData> vehicleData = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicleId);
        return vehicleData.orElse(null);
    }

    public static boolean place(Level level, BaseVehicleData<?> vehicleData, Vec3 position, float yaw, ItemStack itemStack) {
        AbstractVehicle vehicle = vehicleData.construct(level, position, 0, yaw);
        CompoundTag tag = itemStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (Nbt.contains(tag, TAG_STATE, Tag.TAG_COMPOUND)) {
            vehicle.readAdditionalSaveData(Nbt.getCompound(tag, TAG_STATE));
        }
        if (!level.addFreshEntity(vehicle)) {
            return false;
        }
        itemStack.shrink(1);
        return true;
    }

}
