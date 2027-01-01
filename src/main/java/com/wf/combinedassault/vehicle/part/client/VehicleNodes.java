package com.wf.combinedassault.vehicle.part.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.cargo.CargoTransfer;
import com.wf.combinedassault.airdefense.client.AirDefenseProbe;
import com.wf.combinedassault.vehicleai.client.VehicleAIProbe;
import com.wf.combinedassault.ballistics.addon.AddonActions;
import com.wf.combinedassault.ballistics.addon.AddonArmorLayer;
import com.wf.combinedassault.ballistics.addon.AddonFit;
import com.wf.combinedassault.ballistics.addon.AddonTargeting;
import com.wf.combinedassault.ballistics.addon.client.AddonProbe;
import com.wf.combinedassault.ballistics.component.*;
import com.wf.combinedassault.ballistics.component.client.SystemsHud;
import com.wf.combinedassault.ballistics.component.client.SystemsProbe;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.camo.CamoContent;
import com.wf.combinedassault.camo.Finishes;
import com.wf.combinedassault.camo.SprayActions;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.energy.VehicleBattery;
import com.wf.combinedassault.render.entity.vehicle.VehicleRender;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.tow.client.TowRopeNodes;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.interact.Interaction;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionActions;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.part.AccessActions;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.client.HardpointProbe;
import com.wf.combinedassault.weapon.client.LoadoutProbe;
import com.wf.combinedassault.weapon.kit.Hardpoints;
import com.wf.combinedassault.weapon.kit.Loadouts;
import com.wf.combinedassault.weapon.part.*;
import com.wf.combinedassault.weapon.pojo.Bolt;
import com.wf.combinedassault.weapon.pojo.LoadoutInfo;
import com.wf.wflib.armor.api.hull.HullWear;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.probe.api.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Probe nodes on a vehicle, on foot: doors, free seats, hull (storage, systems grid, air defence, repairs without a place),
 * damaged systems at their nearest member, worn armour faces, ERA/slat mounts (kit carried), weapon mounts (modding tool
 * carried), large-bore muzzles (thermite charge carried), exposed ordnance stations (fitting round carried or empty hand).
 */
public final class VehicleNodes {

    private static final String KEY = "access.combinedassault.";
    private static final String PROBE = "probe.combinedassault.";
    private static final int DOOR = 0xFFFFD44A;
    private static final int SEAT = 0xFF4AE8FF;
    private static final int HULL = 0xFFE6E6E6;
    private static final int MOUNT_EMPTY = 0xFF8A8A8A;
    private static final int MOUNT_FITTED = 0xFF9ACD60;
    private static final int WEAPON = 0xFFFF9040;
    private static final int THERMITE = 0xFFFF5A1E;
    /** Seat eye point -> node, m. */
    private static final double SEAT_DROP = 0.3;

    private VehicleNodes() {
    }

    public static void register() {
        ProbeProviders.addEntityNodes(CombinedAssault.modLocation("vehicle_nodes"), entity -> entity instanceof AbstractVehicle, VehicleNodes::nodes,
                ProbeProviders.CAPABILITY_PRIORITY);
    }

    private static void nodes(List<ProbeNode> out, ProbeContext ctx, Entity entity) {
        AbstractVehicle vehicle = (AbstractVehicle) entity;
        Player player = ctx.player();
        float partialTick = ctx.partialTick();
        // Hit / mount poses are tick poses; shift by the hull's interpolation so nodes ride the drawn model.
        Vec3 drift = vehicle.position(partialTick).subtract(vehicle.position());
        if (vehicle.isDestroyed()) {
            if (!player.isPassenger()) {
                TowRopeNodes.eye(out, vehicle, player, drift);
            }
            return;
        }
        if (player.isPassenger()) {
            if (player.getVehicle() == vehicle && LocalVehiclePlayer.instance().input.freeCamera && vehicle.hits() != null) {
                interactions(out, vehicle, player, vehicle.hits(), null, drift, partialTick, true);
            }
            return;
        }
        boolean aimed = ctx.hit() instanceof EntityHitResult hit && hit.getEntity() == vehicle;
        PartUnit<?> looked = aimed ? VectorUtil.pickPartUnit(player, vehicle) : null;
        VehicleHits hits = vehicle.hits();
        boolean tool = ctx.carrying(VehicleContent.MODDING_TOOL.get());
        int from = out.size();

        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part.isDetached()) {
                continue;
            }
            if (AccessActions.isDoor(part) && !vehicle.interactionClaims(part.getId())) {
                Vec3 at = VehicleHits.anchor(hits, part);
                if (hits == null || hits.probeReaches(player.getEyePosition(partialTick).subtract(drift), at, hits.ofPart(part))) {
                    door(out, vehicle, player, (SwitchableUnit<?>) part, at.add(drift), part == looked);
                }
            } else if (tool && part instanceof WeaponUnit unit && unit.isInteractive() && unit.weapons.size() > 1
                    && !unit.isHardpoint()) {
                out.add(new ProbeNode("weapon:" + part.getIndex(), VehicleHits.anchor(hits, part).add(drift),
                        info -> weapon(info, unit)).colour(WEAPON).claimed(part == looked));
            }
        }
        if (hits != null) {
            interactions(out, vehicle, player, hits, looked, drift, partialTick, false);
        }
        TowRopeNodes.add(out, vehicle, player, drift);
        LoadoutInfo loadout = vehicle.loadout();
        PartUnit<?> hardpoint = Loadouts.part(vehicle, loadout);
        if (loadout != null && loadout.payload != null && hardpoint != null && !hardpoint.isDetached()) {
            out.add(new ProbeNode("loadout", VehicleHits.anchor(hits, hardpoint).add(drift),
                    info -> LoadoutProbe.fill(info, ctx, vehicle, loadout, hardpoint))
                    .colour(MOUNT_FITTED).reach(Loadouts.REACH).claimed(hardpoint == looked));
        }
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit && unit.isHardpoint() && !part.isDetached()) {
                out.add(new ProbeNode("hardpoint:" + part.getIndex(), VehicleHits.anchor(hits, part).add(drift),
                        info -> HardpointProbe.fill(info, ctx, unit))
                        .colour(unit.kit() != null ? MOUNT_FITTED : MOUNT_EMPTY).reach(Hardpoints.REACH)
                        .claimed(part == looked));
            }
        }
        if (!vehicle.isRemote() && vehicle.entries().isEmpty()) {
            for (AbstractVehicle.Seat seat : vehicle.seats) {
                if (seat.passengerId != -1 || seat.partUnit.isDetached() || vehicle.zoneBlocks(seat)) {
                    continue;
                }
                Vec3 at = seat.partUnit.worldPositionWithSelfRot(
                        seat.partUnit.getSeatOffset().subtract(0, SEAT_DROP, 0), partialTick);
                out.add(new ProbeNode("seat:" + seat.seatIndex, at, info -> {
                    info.title(PartNames.name(seat.partUnit));
                    ProbeAction board = ProbeAction.of(AccessActions.BOARD, seat.seatIndex, Component.translatable(KEY + "enter"));
                    info.action(!vehicle.hatchOpen(seat) ? board.unavailable(Component.translatable("seat.combinedassault.hatch_closed"))
                            : !vehicle.doorOpen(seat) && !vehicle.mayBoard(player, seat) ? board.unavailable(Component.translatable("seat.combinedassault.door_shut"))
                            : board);
                }).colour(SEAT));
            }
        }
        stations(out, ctx, vehicle);
        systems(out, ctx, vehicle, drift);
        armor(out, ctx, vehicle, drift);
        if (ProbeInventory.has(player, BarrelCharge::thermite)) {
            barrels(out, vehicle, drift);
        }
        if (!vehicle.addonArmor().isEmpty() && carriesAddonKit(player)) {
            AddonTargeting.Target target = aimed ? AddonTargeting.underCrosshair(player) : null;
            AddonArmorLayer layer = vehicle.addonArmor();
            for (int i = 0; i < layer.mounts().size(); i++) {
                int index = i;
                AddonArmorLayer.Pose pose = layer.pose(vehicle, i);
                Vector3f outward = pose.rotation().transform(new Vector3f(0, 0, 1));
                out.add(new ProbeNode("addon:" + i, pose.centre().add(drift),
                        info -> AddonProbe.fill(info, ctx, vehicle, index))
                        .normal(new Vec3(outward)).reach(AddonTargeting.REACH + 1)
                        .colour(layer.state(i).isEmpty() ? MOUNT_EMPTY : MOUNT_FITTED)
                        .claimed(target != null && target.vehicle() == vehicle && target.mount() == i));
            }
        }
        if (hits != null) {
            Vec3 eye = player.getEyePosition(partialTick).subtract(drift);
            // door: / interaction: already probeReaches-sighted; hidden() counts a door's own part => hidden from inside.
            out.subList(from, out.size()).removeIf(node -> !node.key().equals("hull") && !node.key().startsWith("door:")
                    && !node.key().startsWith("interaction:") && hits.hidden(eye, node.at().subtract(drift)));
        }
    }

    /** Vehicle {@code entry} open and in reach: + board, one row per free seat it leads to. */
    private static void door(List<ProbeNode> out, AbstractVehicle vehicle, Player player, SwitchableUnit<?> door, Vec3 at,
                             boolean looked) {
        boolean jammed = door.isDestroyed();
        out.add(new ProbeNode("door:" + door.getIndex(), at, info -> {
            info.title(PartNames.name(door));
            ProbeAction toggle = ProbeAction.of(AccessActions.TOGGLE, door.getIndex(),
                    AccessActions.verb(vehicle, door));
            Component refusal = Hardpoints.doorRefusal(vehicle, door);
            if (refusal == null) {
                refusal = vehicle.openRefusal(door);
            }
            info.action(jammed ? toggle.unavailable(Component.translatable("door.combinedassault.jammed"))
                    : refusal != null ? toggle.unavailable(refusal) : toggle);
            if (vehicle.entries().contains(door) && vehicle.reaches(door, player)) {
                for (AbstractVehicle.Seat seat : vehicle.seats) {
                    if (seat.passengerId == -1 && !seat.partUnit.isDetached() && vehicle.hatchOpen(seat) && vehicle.serves(door, seat)) {
                        info.action(ProbeAction.of(AccessActions.BOARD, seat.seatIndex,
                                Component.translatable(KEY + "enter_seat", PartNames.name(seat.partUnit))));
                    }
                }
            }
        }).colour(jammed ? SystemsHud.colour(ComponentState.BROKEN) : DOOR)
                .claimed(looked));
    }

    /**
     * Def {@code interactions}: a node per posed model node in sight; shown while an eligible action is available.
     * {@code rider}: only {@link InteractionAction#riders} actions.
     */
    private static void interactions(List<ProbeNode> out, AbstractVehicle vehicle, Player player, VehicleHits hits,
                                     @Nullable PartUnit<?> looked, Vec3 drift, float partialTick, boolean rider) {
        Vec3 eye = player.getEyePosition(partialTick).subtract(drift);
        for (int i = 0; i < vehicle.interactions().size(); i++) {
            Interaction entry = vehicle.interactions().get(i);
            int index = i;
            for (int n = 0; n < entry.nodes().size(); n++) {
                int node = entry.nodes().get(n);
                PartUnit<?> owner = hits.partUnitOf(node);
                Vec3 at = hits.origin(node);
                if (owner != null && owner.isDetached() || !hits.probeReaches(eye, at, VehicleHits.NONE)) {
                    continue;
                }
                InteractionContext ctx = new InteractionContext(player, vehicle, entry, at, PartNames::name);
                boolean any = false;
                for (InteractionAction action : entry.actions()) {
                    any |= (!rider || action.riders()) && action.available(ctx);
                }
                if (any) {
                    out.add(new ProbeNode("interaction:" + i + ":" + n, at.add(drift), info -> fill(info, entry, index, ctx,
                            rider)).colour(DOOR)
                            .claimed(owner != null && owner == looked));
                }
            }
        }
    }

    private static void fill(ProbeInfo info, Interaction entry, int index, InteractionContext ctx, boolean rider) {
        String spelled = entry.id().replace('_', ' ');
        spelled = spelled.substring(0, 1).toUpperCase(Locale.ROOT) + spelled.substring(1);
        info.title(entry.name() != null ? Component.translatableWithFallback(entry.name(), spelled)
                : Component.literal(spelled));
        for (int a = 0; a < entry.actions().size(); a++) {
            if (rider && !entry.actions().get(a).riders()) {
                continue;
            }
            int action = a;
            entry.actions().get(a).describe(ctx, info);
            entry.actions().get(a).offer(ctx, new InteractionAction.Rows() {
                @Override
                public void add(int arg, Component label, @Nullable Component refusal) {
                    add(arg, label, refusal, ItemStack.EMPTY);
                }

                @Override
                public void add(int arg, Component label, @Nullable Component refusal, ItemStack icon) {
                    ProbeAction row = ProbeAction.of(InteractionActions.INTERACT, InteractionActions.arg(index, action, arg), label);
                    if (!icon.isEmpty()) {
                        row = row.withIcon(new ProbeElement.Icon(icon, 10, false));
                    }
                    info.action(refusal != null ? row.unavailable(refusal) : row);
                }
            });
        }
    }

    /** Holder stations, weapon {@code round_bones} stations ({@link StationActions}). */
    private static void stations(List<ProbeNode> out, ProbeContext ctx, AbstractVehicle vehicle) {
        Player player = ctx.player();
        float partialTick = ctx.partialTick();
        boolean emptyHand = player.getMainHandItem().isEmpty();
        VehicleModelInstance model = null;
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part.isDetached()) {
                continue;
            }
            if (part instanceof MissileHolderUnit holder) {
                for (int i = 0; i < holder.getCapacity(); i++) {
                    int slot = i;
                    VehicleCubeGroup.GlobalTransform at = holder.stationInModel(i, partialTick);
                    ItemStack round = holder.round(i);
                    ItemStack carried = ProbeInventory.find(player, s -> holder.canLoad(slot, s));
                    if (at == null || round.isEmpty() && carried.isEmpty() && !vehicle.hasContainer()
                            || !round.isEmpty() && !emptyHand && carried.isEmpty()) {
                        continue;
                    }
                    int arg = StationActions.holder(part.getIndex(), i);
                    out.add(new ProbeNode("station:" + arg, toWorld(vehicle, at.offset().toVector3f(), partialTick),
                            info -> station(info, PartNames.name(holder), slot + 1, round, carried, arg))
                            .colour(round.isEmpty() ? MOUNT_EMPTY : MOUNT_FITTED));
                }
            } else if (part instanceof WeaponUnit unit) {
                for (int w = 0; w < unit.getIndexedWeapons().size(); w++) {
                    AbstractVehicleWeapon<?> weapon = StationActions.stationed(part, w);
                    if (weapon == null) {
                        continue;
                    }
                    if (model == null) {
                        model = VehicleRender.activeModelInstance(vehicle);
                        if (model == null || !model.posed()) {
                            return;
                        }
                    }
                    List<String> bones = weapon.getRoundBones();
                    int fired = bones.size() - weapon.getRemainAmmo();
                    ItemStack carried = ProbeInventory.find(player, s -> StationActions.fits(weapon, s));
                    int arg = StationActions.weapon(part.getIndex(), w);
                    for (int b = 0; b < bones.size(); b++) {
                        boolean loaded = b >= fired;
                        // Next to fill / next to empty: the only bones a load / unload changes.
                        boolean next = loaded ? b == fired && (emptyHand || !carried.isEmpty())
                                : b == fired - 1 && (!carried.isEmpty() || vehicle.hasContainer());
                        int bone = model.boneIndex(bones.get(b));
                        if (!next || bone < 0) {
                            continue;
                        }
                        ItemStack round = loaded ? weapon.getLoadedRound() : ItemStack.EMPTY;
                        Vector3f at = model.globalTransform(bone).getTranslation(new Vector3f());
                        int number = b + 1;
                        out.add(new ProbeNode("station:" + arg + ":" + b, toWorld(vehicle, at, partialTick),
                                info -> station(info, weapon.getDisplayName(), number, round, carried, arg))
                                .colour(loaded ? MOUNT_FITTED : MOUNT_EMPTY));
                    }
                }
            }
        }
    }

    private static void station(ProbeInfo info, Component name, int number, ItemStack round, ItemStack carried, int arg) {
        info.title(Component.translatable(PROBE + "station", name, number));
        info.entry(Component.translatable(PROBE + "station_round"), round.isEmpty()
                ? Component.translatable(PROBE + "station_empty") : round.getHoverName());
        if (round.isEmpty()) {
            ProbeAction load = ProbeAction.of(StationActions.LOAD, arg, carried.isEmpty()
                    ? Component.translatable(PROBE + "station_load_storage")
                    : Component.translatable(PROBE + "station_load", carried.getHoverName()));
            info.action(carried.isEmpty() ? load : load.withIcon(new ProbeElement.Icon(carried, 10, false)));
        } else {
            info.action(ProbeAction.of(StationActions.UNLOAD, arg, Component.translatable(PROBE + "station_unload",
                    round.getHoverName())).withIcon(new ProbeElement.Icon(round, 10, false)));
            if (!carried.isEmpty()) {
                info.action(ProbeAction.of(StationActions.LOAD, arg, Component.translatable(PROBE + "station_load",
                        carried.getHoverName())).withIcon(new ProbeElement.Icon(carried, 10, false)));
            }
        }
    }

    private static void battery(ProbeInfo info, Player player, AbstractVehicle vehicle) {
        ItemStack battery = vehicle.batteryItem();
        String charge = battery.isEmpty() ? null : EnergyProbe.batteryCharge(battery);
        info.entry(Component.translatable(PROBE + "battery"), battery.isEmpty()
                ? Component.translatable(PROBE + "station_empty")
                : Component.empty().append(battery.getHoverName()).append(charge == null ? "" : charge));
        if (battery.isEmpty()) {
            ItemStack carried = ProbeInventory.find(player, VehicleBattery::isBattery);
            if (!carried.isEmpty()) {
                info.action(ProbeAction.of(BatteryActions.LOAD, 0, Component.translatable(PROBE + "battery_load",
                        carried.getHoverName())).withIcon(new ProbeElement.Icon(carried, 10, false)));
            }
        } else {
            info.action(ProbeAction.of(BatteryActions.UNLOAD, 0, Component.translatable(PROBE + "battery_unload",
                    battery.getHoverName())).withIcon(new ProbeElement.Icon(battery, 10, false)));
        }
    }

    /** Vehicle model frame -> world, as {@link VehicleRender#applyVehicleRotation} draws it. */
    private static Vec3 toWorld(AbstractVehicle vehicle, Vector3f model, float partialTick) {
        Vec3 c = vehicle.centerOffset;
        Vector3f arm = vehicle.rotYXZ(partialTick).transform(model.sub((float) c.x, (float) c.y, (float) c.z));
        return vehicle.position(partialTick).add(c).add(arm.x, arm.y, arm.z);
    }

    private static void spray(ProbeInfo info, ProbeContext ctx, AbstractVehicle vehicle) {
        if (!ctx.carrying(CamoContent.SPRAY_CAN.get())) {
            return;
        }
        List<ResourceLocation> finishes = Finishes.of(vehicle.getDisplayId());
        if (finishes.size() < 2) {
            return;
        }
        ProbeElement icon = new ProbeElement.Icon(new ItemStack(CamoContent.SPRAY_CAN.get()), 10, false);
        for (int i = 0; i < finishes.size(); i++) {
            Component name = Finishes.name(finishes.get(i));
            if (finishes.get(i).equals(vehicle.getDisplayId())) {
                info.entry(Component.translatable(PROBE + "finish"), name);
            } else {
                info.action(ProbeAction.of(SprayActions.SPRAY, i, Component.translatable(PROBE + "spray", name)).withIcon(icon));
            }
        }
    }

    /** Hull node: grid + rows of damaged systems without geometry; each placed damaged system its own node. */
    private static void systems(List<ProbeNode> out, ProbeContext ctx, AbstractVehicle vehicle, Vec3 drift) {
        List<VehicleSystems.Cell> cells = VehicleSystems.cells(vehicle);
        Vec3 eye = ctx.player().getEyePosition(ctx.partialTick());
        List<VehicleSystems.Cell> unplaced = new ArrayList<>();
        for (VehicleSystems.Cell cell : cells) {
            if (cell.ratio() >= 1) {
                continue;
            }
            Vec3 at = nearest(vehicle, cell, eye);
            if (at == null) {
                unplaced.add(cell);
                continue;
            }
            out.add(new ProbeNode("system:" + cell.key(), at.add(drift), info -> {
                info.title(title(cell), SystemsHud.colour(cell.state()));
                info.entry(Component.translatable(PROBE + "condition"), Component.translatable(cell.state().translationKey()));
                SystemsProbe.repair(info, ctx, cell);
            }).colour(SystemsHud.colour(cell.state())));
        }
        out.add(new ProbeNode("hull", vehicle.getBoundingBox().getCenter().add(drift), info -> {
            info.title(vehicle.getDisplayName());
            ItemStack held = ctx.player().getMainHandItem();
            // UAV + item it takes: no hull action => use falls through to the strap / missile load.
            boolean takesHeld = vehicle.isRemote() && (Loadouts.strapIndex(vehicle, held) >= 0
                    || MissileHolderUnit.couldLoad(vehicle, held));
            if (vehicle.hasContainer() && !takesHeld) {
                info.action(ProbeAction.of(AccessActions.STORAGE, 0, Component.translatable(KEY + "storage")));
                List<AbstractVehicle> partners = CargoTransfer.partners(vehicle, ctx.player());
                if (partners.size() >= CargoTransfer.WHEEL_FROM) {
                    info.action(ProbeAction.of(CargoTransfer.WHEEL, Component.translatable(KEY + "transfer_wheel")));
                } else {
                    for (AbstractVehicle other : partners) {
                        info.action(ProbeAction.of(CargoTransfer.TRANSFER, other.getId(),
                                Component.translatable(KEY + "transfer", other.getDisplayName())));
                    }
                }
            }
            if (vehicle.pickup && !vehicle.isDestroyed() && !takesHeld) {
                ProbeAction pickUp = ProbeAction.of(AccessActions.PICK_UP, 0, Component.translatable(KEY + "pick_up"));
                info.action(vehicle.isVehicle() || vehicle.isPassenger()
                        ? pickUp.unavailable(Component.translatable(KEY + "pick_up.occupied")) : pickUp);
            }
            EnergyProbe.append(info, vehicle);
            if (vehicle.hasBatterySlot() && !vehicle.ownScreen()) {
                battery(info, ctx.player(), vehicle);
            }
            lock(info, ctx.player(), vehicle);
            spray(info, ctx, vehicle);
            SystemsProbe.grid(info, cells);
            AirDefenseProbe.append(info, ctx, vehicle);
            VehicleAIProbe.append(info, ctx, vehicle);
            for (VehicleSystems.Cell cell : unplaced) {
                SystemsProbe.repair(info, ctx, cell);
            }
        }).colour(HULL).radius(0.5));
    }

    private static void lock(ProbeInfo info, Player player, AbstractVehicle vehicle) {
        VehicleLock mode = VehicleLock.of(vehicle);
        info.entry(Component.translatable(PROBE + "lock"), Component.translatable(PROBE + "lock." + mode.name().toLowerCase(Locale.ROOT)));
        boolean foreign = mode != VehicleLock.OPEN && !VehicleLock.owner(vehicle).filter(player.getUUID()::equals).isPresent()
                && !player.hasPermissions(2);
        for (VehicleLock target : VehicleLock.values()) {
            if (target == mode) {
                continue;
            }
            ProbeAction row = ProbeAction.of(AccessActions.LOCK, target.ordinal(),
                    Component.translatable(KEY + "lock." + target.name().toLowerCase(Locale.ROOT)));
            info.action(foreign ? row.unavailable(Component.translatable("lock.combinedassault.owned")) : row);
        }
    }

    /** One node per worn armour face, at the face centre of the main box. */
    private static void armor(List<ProbeNode> out, ProbeContext ctx, AbstractVehicle vehicle, Vec3 drift) {
        VehicleCubeOBB main = vehicle.getMainCubeOBB();
        if (vehicle.armorProfile == null || !vehicle.armorProfile.isDefined() || main == null) {
            return;
        }
        HullWear regions = vehicle.hullWear();
        OBB box = main.obb();
        Vector3f[] axes = box.getAxes();
        Vector3f ext = box.extents();
        for (HullWear.Face face : HullWear.Face.VALUES) {
            if (!regions.worn(face) || vehicle.armorProfile.nominal(face.profile) <= 0) {
                continue;
            }
            int axis = switch (face) {
                case LEFT, RIGHT -> 0;
                case TOP, BOTTOM -> 1;
                case FRONT, REAR -> 2;
            };
            float sign = face == HullWear.Face.REAR || face == HullWear.Face.RIGHT
                    || face == HullWear.Face.BOTTOM ? -1 : 1;
            Vec3 normal = new Vec3(new Vector3f(axes[axis]).mul(sign));
            Vec3 at = box.centerVec().add(normal.scale(ext.get(axis)));
            float integrity = regions.integrity(face);
            ComponentState state = ComponentState.of(integrity);
            out.add(new ProbeNode("armor:" + face.ordinal(), at.add(drift), info -> {
                info.title(Component.translatable(PROBE + "armor." + face.key()), SystemsHud.colour(state));
                info.entry(Component.translatable(PROBE + "integrity"),
                        Component.literal(Math.round(integrity * 100) + "%"));
                ProbeAction repair = ProbeAction.of(ArmorRepair.ACTION, face.ordinal(),
                        Component.translatable(PROBE + "armor_repair")).timed(ArmorRepair.TICKS);
                ItemStack tool = SystemRepair.tool(ctx.player(), ComponentKind.HULL);
                if (!tool.isEmpty()) {
                    repair = repair.withIcon(new ProbeElement.Icon(tool, 10, false));
                }
                Component refusal = ArmorRepair.refusal(ctx.player(), vehicle, face);
                info.action(refusal == null ? repair : repair.unavailable(refusal));
            }).colour(SystemsHud.colour(state)).normal(normal));
        }
    }

    /** Large-bore muzzles: drop a carried thermite charge down the barrel. */
    private static void barrels(List<ProbeNode> out, AbstractVehicle vehicle, Vec3 drift) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (!(part instanceof WeaponUnit unit) || !BarrelCharge.accepts(unit)) {
                continue;
            }
            List<Bolt> bolts = unit.getBolts();
            for (int b = 0; b < bolts.size(); b++) {
                Vec3[] muzzle = BarrelCharge.muzzle(unit, bolts.get(b));
                int arg = BarrelCharge.arg(unit.getIndex(), b);
                out.add(new ProbeNode("barrel:" + arg, muzzle[0].add(drift), info -> {
                    info.title(PartNames.name(unit));
                    info.action(ProbeAction.of(BarrelCharge.ACTION, arg,
                            Component.translatable(PROBE + "barrel_charge")).timed(BarrelCharge.INSERT_TICKS));
                }).colour(THERMITE).normal(muzzle[1]).reach(BarrelCharge.REACH));
            }
        }
    }

    @Nullable
    private static Vec3 nearest(AbstractVehicle vehicle, VehicleSystems.Cell cell, Vec3 eye) {
        Vec3 best = null;
        for (VehicleSystems.Member member : cell.members()) {
            Vec3 at = member.anchor(vehicle);
            if (at != null && (best == null || at.distanceToSqr(eye) < best.distanceToSqr(eye))) {
                best = at;
            }
        }
        return best;
    }

    private static Component title(VehicleSystems.Cell cell) {
        Component kind = Component.translatable(cell.kind().translationKey());
        return switch (cell.side()) {
            case LEFT -> Component.translatable(PROBE + "side.left", kind);
            case RIGHT -> Component.translatable(PROBE + "side.right", kind);
            case NONE -> kind;
        };
    }

    private static void weapon(ProbeInfo info, WeaponUnit unit) {
        info.title(PartNames.name(unit));
        ProbeElement icon = new ProbeElement.Icon(new ItemStack(VehicleContent.MODDING_TOOL.get()), 10, false);
        int current = unit.getCurrentWeaponIndex();
        for (int i = 0; i < unit.weapons.size(); i++) {
            if (!unit.carries(unit.weapons.get(i))) {
                continue;
            }
            Component name = unit.proxyWeapon(unit.weapons.get(i)).getDisplayName();
            if (i == current) {
                info.entry(Component.translatable(PROBE + "weapon"), name);
            } else {
                info.action(ProbeAction.of(WeaponActions.SELECT, WeaponActions.arg(unit.getIndex(), i),
                        Component.translatable(PROBE + "select_weapon", name)).withIcon(icon));
            }
        }
    }

    /** Any fit, slat stock or a hull repair tool. */
    private static boolean carriesAddonKit(Player player) {
        return ProbeInventory.has(player, stack -> AddonFit.ofItem(stack.getItem()) != null
                || stack.is(AddonActions.SLAT_STOCK)) || !SystemRepair.tool(player, ComponentKind.HULL).isEmpty();
    }
}
