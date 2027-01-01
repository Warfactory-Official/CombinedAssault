package com.wf.combinedassault.vehicle.entity;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.cargo.fill.CargoSummary;
import com.wf.combinedassault.cargo.HoldRules;
import com.wf.combinedassault.cargo.VehicleStorageMenu;
import com.wf.combinedassault.cargo.pojo.StorageInfo;
import com.wf.wflib.core.api.WFSystems;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HasCustomInventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Math;

import java.util.List;
import com.wf.wflib.platform.nbt.Nbt;

public abstract class ContainerCraft extends Entity implements ContainerEntity, HasCustomInventoryScreen {

    private static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(ContainerCraft.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> MAX_HEALTH = SynchedEntityData.defineId(ContainerCraft.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<CompoundTag> CARGO_FILL = SynchedEntityData.defineId(ContainerCraft.class, EntityDataSerializers.COMPOUND_TAG);
    /** Ticks between hold summaries. */
    public static final int FILL_INTERVAL = 10;
    /** glTF {@code cargo_fill} boxes. */
    protected List<ModelMounts.Mount> cargoFills = List.of();
    private final InvWrapper itemHandler = new InvWrapper(this);
    protected double lerpX;
    protected double lerpY;
    protected double lerpZ;
    protected int lerpSteps;
    /**
     * The hold. Not final and not sized from {@link #getContainerSize()}: the size is data-driven and
     * arrives after construction, so this starts at the historical fixed size and is resized in place
     * by {@link #setContainerSize(int)} once the vehicle knows what it declared.
     */
    protected NonNullList<ItemStack> items = NonNullList.withSize(StorageInfo.DEFAULT_SLOTS, ItemStack.EMPTY);
    public float healthO = -1;
    public int hurtTick = 0;

    protected ContainerCraft(EntityType<? extends Entity> pEntityType, Level pLevel) {
        super(pEntityType, pLevel);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(HEALTH, -1F);
        builder.define(MAX_HEALTH, -1F);
        builder.define(CARGO_FILL, new CompoundTag());
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag compound) {
        ContainerHelper.saveAllItems(compound, this.getItemStacks(), this.registryAccess());
        compound.putFloat("MaxHealth", this.getMaxHealth());
        compound.putFloat("Health", this.getHealth());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag compound) {
        ContainerHelper.loadAllItems(compound, this.getItemStacks(), this.registryAccess());
        onContentsChanged();
        if (Nbt.contains(compound, "MaxHealth", 99)) {
            this.setMaxHealth(Nbt.getFloat(compound, "MaxHealth"));
        }
        if (Nbt.contains(compound, "Health", 99)) {
            this.setHealth(Nbt.getFloat(compound, "Health"));
        }
    }

    @Override
    public void lerpTo(double pX, double pY, double pZ, float pYaw, float pPitch, int pPosRotationIncrements) {
        this.lerpX = pX;
        this.lerpY = pY;
        this.lerpZ = pZ;
        this.lerpSteps = reportSteps(0);
    }

    private final int[] lastReport = new int[2];

    /**
     * Steps toward a report re-armed every tick trail the server by steps - 1 ticks of travel; a stop is drawn over
     * ~2 x steps. On-time reports => 2; late => 3 (jitter). Was 3 always. TODO: buffered interpolation.
     */
    protected int reportSteps(int channel) {
        int gap = tickCount - lastReport[channel];
        lastReport[channel] = tickCount;
        return gap <= 1 ? 2 : 3;
    }

    /**
     * Client: moving, and the server has been silent. Stepping on runs the hull further ahead than a deck rider can be
     * carried back.
     */
    protected boolean outranServer() {
        return tickCount - lastReport[0] > SILENT_TICKS && getDeltaMovement().lengthSqr() > SILENT_SPEED_SQR;
    }

    private static final int SILENT_TICKS = 10;
    private static final double SILENT_SPEED_SQR = 0.25;

    /** What the server last said about where this is, which is what a rider's frame is derived from. */
    @Override
    public double lerpTargetX() {
        return this.lerpSteps > 0 ? this.lerpX : this.getX();
    }

    @Override
    public double lerpTargetY() {
        return this.lerpSteps > 0 ? this.lerpY : this.getY();
    }

    @Override
    public double lerpTargetZ() {
        return this.lerpSteps > 0 ? this.lerpZ : this.getZ();
    }

    @Override
    public void tick() {
        super.tick();
        tickHurt();
        // Polled: menus shrink stacks in place without a notification.
        if (!cargoFills.isEmpty() && !level().isClientSide() && (tickCount + getId()) % FILL_INTERVAL == 0) {
            entityData.set(CARGO_FILL, CargoSummary.of(this));
        }
    }

    public List<ModelMounts.Mount> cargoFills() {
        return cargoFills;
    }

    /** Both sides: {@link CargoSummary} of the hold; same instance until it changes. */
    public CompoundTag cargoFill() {
        return entityData.get(CARGO_FILL);
    }

    protected void tickHurt() {
        if (healthO == -1) {
            healthO = getHealth();
            return;
        }
        if (hurtTick > 0) {
            hurtTick--;
            if (hurtTick <= 0) {
                healthO = getHealth();
            }
        } else if (healthO != getHealth()) {
            hurtTick = 10;
        }
    }

    public InvWrapper getItemHandler() {
        return itemHandler;
    }

    public float getHealth() {
        return this.entityData.get(HEALTH);
    }

    public void setHealth(float health) {
        this.entityData.set(HEALTH, Mth.clamp(health, 0.0F, this.getMaxHealth()));
    }

    public float getMaxHealth() {
        return this.entityData.get(MAX_HEALTH);
    }

    public void setMaxHealth(float maxHealth) {
        this.entityData.set(MAX_HEALTH, maxHealth);
    }

    @Override
    public NonNullList<ItemStack> getItemStacks() {
        return this.items;
    }

    @Override
    public void clearItemStacks() {
        this.items.clear();
        onContentsChanged();
    }

    protected void pushEntities() {
        if (this.level().isClientSide()) {
            this.level().getEntities(EntityTypeTest.forClass(Player.class), this.getBoundingBox(), EntitySelector.pushableBy(this))
                    .forEach(entity -> entity.push(this));
        } else {
            List<Entity> list = this.level().getEntities(this, this.getBoundingBox(), EntitySelector.pushableBy(this));
            if (!list.isEmpty()) {
                int i = this.level().getGameRules().getInt(GameRules.RULE_MAX_ENTITY_CRAMMING);
                if (i > 0 && list.size() > i - 1 && this.random.nextInt(4) == 0) {
                    int j = 0;
                    for (int k = 0; k < list.size(); ++k) {
                        if (!list.get(k).isPassenger()) {
                            ++j;
                        }
                    }
                    if (j > i - 1) {
                        this.hurt(this.damageSources().cramming(), 6.0F);
                    }
                }
                for (int l = 0; l < list.size(); ++l) {
                    Entity entity = list.get(l);
                    entity.push(this);
                }
            }
        }
    }

    /** Mounted on a carrier: the carrier's hold stands in for this one ({@link #borrowedHold}); own {@link #items} stay empty. */
    protected boolean borrowsHold() {
        return false;
    }

    /** Root hold of the carrier chain; null => it has none. Only read while {@link #borrowsHold}. */
    @Nullable
    protected ContainerCraft borrowedHold() {
        return null;
    }

    public float getContainerFillRate() {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            return hold == null ? 0 : hold.getContainerFillRate();
        }
        return (float) this.items.stream().filter(itemStack -> !itemStack.isEmpty()).toList().size() / getContainerSize();
    }

    @Override
    public int getContainerSize() {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            return hold == null ? 0 : hold.getContainerSize();
        }
        return this.items.size();
    }

    @Override
    public boolean canPlaceItem(int slot, @NotNull ItemStack stack) {
        return HoldRules.accepts(stack);
    }

    /** Own stacks only: a vehicle sharing its carrier's hold holds nothing. */
    public boolean holdsItems() {
        return this.items.stream().anyMatch(stack -> !stack.isEmpty());
    }

    /**
     * Resizes the hold, keeping what still fits.
     *
     * <p>Shrinking drops the tail rather than spilling it, because the only thing that shrinks a hold is
     * a pack edit, and a pack edit is not an event the world should rain items over.
     */
    public void setContainerSize(int slots) {
        int target = Mth.clamp(slots, 0, StorageInfo.MAX_SLOTS);
        if (target == this.items.size()) {
            return;
        }
        if (slots > StorageInfo.MAX_SLOTS) {
            CombinedAssault.LOGGER.warn("requested container size {} exceeds the maximum of {}, clamped", slots, StorageInfo.MAX_SLOTS);
        }
        NonNullList<ItemStack> resized = NonNullList.withSize(target, ItemStack.EMPTY);
        for (int slot = 0, kept = Math.min(target, this.items.size()); slot < kept; slot++) {
            resized.set(slot, this.items.get(slot));
        }
        this.items = resized;
        onContentsChanged();
    }

    /** Called whenever the hold's contents change. Subclasses use it to recount cargo weight. */
    protected void onContentsChanged() {
    }

    @NotNull
    @Override
    public ItemStack getItem(int slot) {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            return hold == null ? ItemStack.EMPTY : hold.getItem(slot);
        }
        if (!this.hasContainer() || slot >= this.getContainerSize() || slot < 0) {
            return ItemStack.EMPTY;
        }
        return this.items.get(slot);
    }

    @NotNull
    @Override
    public ItemStack removeItem(int slot, int pAmount) {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            return hold == null ? ItemStack.EMPTY : hold.removeItem(slot, pAmount);
        }
        if (!this.hasContainer() || slot >= this.getContainerSize() || slot < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = ContainerHelper.removeItem(this.items, slot, pAmount);
        if (!removed.isEmpty()) {
            onContentsChanged();
        }
        return removed;
    }

    @Override
    public @NotNull ItemStack removeItemNoUpdate(int slot) {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            return hold == null ? ItemStack.EMPTY : hold.removeItemNoUpdate(slot);
        }
        if (!this.hasContainer() || slot >= this.getContainerSize() || slot < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack itemstack = this.items.get(slot);
        if (itemstack.isEmpty()) {
            return ItemStack.EMPTY;
        } else {
            this.items.set(slot, ItemStack.EMPTY);
            onContentsChanged();
            return itemstack;
        }
    }

    @Override
    public void setItem(int slot, ItemStack pStack) {
        if (borrowsHold()) {
            ContainerCraft hold = borrowedHold();
            if (hold != null) {
                hold.setItem(slot, pStack);
            }
            return;
        }
        if (!this.hasContainer() || slot >= this.getContainerSize() || slot < 0) {
            return;
        }
        var limit = Math.min(this.getMaxStackSize(), pStack.getMaxStackSize());
        if (!pStack.isEmpty() && pStack.getCount() > limit) {
            CombinedAssault.LOGGER.warn("try inserting ItemStack {} exceeding the maximum stack size: {}, clamped to {}", pStack.getItem(), limit, limit);
            pStack.setCount(limit);
        }
        this.items.set(slot, pStack);
        onContentsChanged();
    }

    @Override
    public void setChanged() {}

    @Override
    public boolean stillValid(Player pPlayer) {
        return this.hasContainer() && !this.isRemoved();
    }

    @Override
    public void clearContent() {
        if (borrowsHold()) {
            return;
        }
        this.items.clear();
        onContentsChanged();
    }

    public boolean hasContainer() {
        return this.getContainerSize() > 0;
    }

    @Override
    public void openCustomInventoryScreen(Player pPlayer) {
        if (!hasContainer() || !WFSystems.enabled(CombinedAssault.MOD_ID + ":cargo")) {
            return;
        }
        // The size travels with the open, because the client has to build the same slot count before
        // the first content sync and has no copy of this container to read it from.
        pPlayer.openMenu(this, buffer -> buffer.writeVarInt(getContainerSize()));
        if (!pPlayer.level().isClientSide()) {
            this.gameEvent(GameEvent.CONTAINER_OPEN, pPlayer);
        }
    }

    @Override
    public @Nullable ResourceKey<LootTable> getLootTable() {
        return null;
    }

    @Override
    public void setLootTable(@Nullable ResourceKey<LootTable> pLootTable) {}

    @Override
    public long getLootTableSeed() {
        return 0;
    }

    @Override
    public void setLootTableSeed(long pLootTableSeed) {}

    @Override
    public @Nullable AbstractContainerMenu createMenu(int pContainerId, Inventory pPlayerInventory, Player pPlayer) {
        if (!pPlayer.isSpectator()) {
            return new VehicleStorageMenu(pContainerId, pPlayerInventory, this);
        }
        return null;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean shouldBeSaved() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

}
