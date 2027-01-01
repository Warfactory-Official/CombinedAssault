package com.wf.combinedassault.vehicle.control;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.client.KeyContext;
import com.wf.combinedassault.crane.client.BoomCraneControl;
import com.wf.combinedassault.tow.client.TowKeys;
import com.wf.combinedassault.tow.net.TowCoupleMessage;
import static com.wf.combinedassault.vehicle.client.VehicleKeys.seatOf;
import com.mojang.blaze3d.platform.InputConstants;
import com.wf.combinedassault.aircraft.AircraftConfig;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.cargo.ParachutePackItem;
import com.wf.combinedassault.cargo.message.ClientOpenParachute;
import com.wf.combinedassault.pack.VehicleWeaponTypes;
import com.wf.combinedassault.radar.client.RadarExpanded;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLockMessage;
import com.wf.combinedassault.vehicle.message.ClientVehicleCommand;
import com.wf.combinedassault.vehicle.message.ClientVehicleMoveControl;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.screen.VehicleScreens;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleLoadedWeapon;
import com.wf.combinedassault.weapon.client.AmmoSelect;
import com.wf.combinedassault.weapon.client.StationAds;
import com.wf.combinedassault.weapon.message.ClientVehicleSwitchWeapon;
import com.wf.combinedassault.weapon.part.WeaponBayUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.wflib.countermeasure.api.Countermeasures;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static com.wf.combinedassault.vehicle.client.VehicleKeys.*;

@EventBusSubscriber(value = Dist.CLIENT)
public class InputHandler {

    private static float playerXRotO;
    private static float controlXRotO;
    private static float controlYRotO;

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        handleVehicleAction(event.getKey(), event.getScanCode(), event.getAction());
    }

    @SubscribeEvent
    public static void onKey(InputEvent.MouseButton.Pre event) {
        handleVehicleAction(event.getButton(), 0, event.getAction());
        handleMagnificationChange();
    }

    /** Keyboard or mouse event of {@code mapping}, in its context. */
    public static boolean matchesKey(KeyMapping mapping, int key, int scanCode) {
        InputConstants.Key pressed = key == GLFW.GLFW_KEY_UNKNOWN
                ? InputConstants.Type.SCANCODE.getOrCreate(scanCode) : InputConstants.Type.KEYSYM.getOrCreate(key);
        return mapping.isActiveAndMatches(pressed)
                || mapping.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(key));
    }

    private static void handleVehicleAction(int key, int scanCode, int action) {
        var mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.gameMode == null) {
            return;
        }
        if (mc.screen != null) {
            // Last input held, as the server would; a gap would stop the prediction.
            if (player.getVehicle() instanceof AbstractVehicle vehicle && player.equals(vehicle.operatorChannel.get())) {
                ControlUnit held = new ControlUnit();
                held.copyFrom(vehicle.controlUnit);
                sendControl(vehicle, held);
            }
            return;
        }
        LocalVehiclePlayer instance = LocalVehiclePlayer.instance();
        if (action == GLFW.GLFW_PRESS) {
            if (instance.onVehicle()) {
                AbstractVehicle vehicle = instance.vehicle;
                WeaponUnit weaponUnit = instance.getWeaponUnit();
                WeaponUnit sight = instance.sightUnit();
                if (BoomCraneControl.press(vehicle, player, key, scanCode)) {
                    return;
                }
                if (matchesKey(MAGNIFICATION_CHANGE, key, scanCode) && instance.periscopeSeat()) {
                    instance.periscopeOn = !instance.periscopeOn;
                } else if (matchesKey(SWITCH_VIEW, key, scanCode)) {
                    instance.switchViewType(null);
                } else if (matchesKey(SWITCH_SCOPE, key, scanCode) && instance.periscope()) {
                    instance.stepPeriscopeZoom();
                } else if (matchesKey(SWITCH_SCOPE, key, scanCode)) {
                    if (instance.lensUav() && weaponUnit != null) {
                        if (instance.lensSight()) {
                            weaponUnit.stepZoom();
                        } else {
                            instance.switchViewType(LocalVehiclePlayer.ViewType.OPERATOR);
                        }
                    } else if (sight != null && instance.sightScreenSeat() && instance.viewType == LocalVehiclePlayer.ViewType.SCOPE) {
                        sight.stepZoom();
                    } else if (sight != null) {
                        if (instance.viewType != LocalVehiclePlayer.ViewType.SCOPE) {
                            instance.switchViewType(LocalVehiclePlayer.ViewType.SCOPE);
                        } else {
                            instance.switchViewType(LocalVehiclePlayer.ViewType.THIRD_PERSON);
                        }
                    }
                } else if (matchesKey(OPEN_INVENTORY, key, scanCode)) {
                    player.sendOpenInventory();
                } else if (matchesKey(TOGGLE_ENGINE, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Engine());
                } else if (matchesKey(TOGGLE_LANDING_GEAR, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Gear());
                } else if (vehicle instanceof FixedWingVehicle && matchesKey(TOGGLE_AIRBRAKE, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Airbrake());
                } else if (vehicle instanceof FixedWingVehicle plane && plane.hasAutopilot && matchesKey(TOGGLE_AUTOPILOT, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Autopilot());
                } else if (vehicle instanceof GroundVehicle ground && ground.transmission != null
                        && (matchesKey(SHIFT_UP, key, scanCode) || matchesKey(SHIFT_DOWN, key, scanCode))) {
                    if (!ground.automatic() && player.equals(vehicle.operatorChannel.get())) {
                        if (!ground.selectGear(matchesKey(SHIFT_UP, key, scanCode) ? 1 : -1)) {
                            instance.sendMessage("tips.gear.reverse_moving");
                        }
                    }
                } else if (matchesKey(FLAPS_DOWN, key, scanCode) || matchesKey(FLAPS_UP, key, scanCode)) {
                    send(vehicle, new VehicleCommand.FlapStep(matchesKey(FLAPS_DOWN, key, scanCode) ? 1 : -1));
                } else if (matchesKey(TARGET_LOCK, key, scanCode)) {
                    if (weaponUnit != null) {
                        weaponUnit.toggleTargetLock();
                    }
                } else if (vehicle instanceof RotaryWingVehicle && matchesKey(TOGGLE_HOVER_MODE, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Hover());
                } else if (matchesKey(TOGGLE_RADAR, key, scanCode)) {
                    send(vehicle, new VehicleCommand.Radar());
                } else if (matchesKey(SECONDARY_WEAPON_SWITCH, key, scanCode)) {
                    if (weaponUnit != null) {
                        PacketDistributor.sendToServer(new ClientVehicleSwitchWeapon(vehicle.getId(), ClientVehicleSwitchWeapon.WeaponSwitchType.SECONDARY, true));
                    }
                } else if (matchesKey(DECOY_FLARE_LAUNCH, key, scanCode) || matchesKey(SMOKE_GRENADE_LAUNCH, key, scanCode)) {
                    if (weaponUnit != null) {
                        boolean flares = matchesKey(DECOY_FLARE_LAUNCH, key, scanCode);
                        weaponUnit.independentWeapons.stream()
                                .filter(vehicleWeapon -> vehicleWeapon instanceof VehicleLoadedWeapon loaded
                                        && (flares && loaded.isType(VehicleWeaponTypes.DECOY_FLARE)
                                        || loaded.isType(VehicleWeaponTypes.GRENADE) && loaded.isAmmoForWeapon(
                                        new ItemStack(Countermeasures.SMOKE_GRENADE_ITEM.get()))))
                                .forEach(AbstractVehicleWeapon::doClientShoot);
                    }
                } else if (matchesKey(TOGGLE_SEEKER, key, scanCode)) {
                    if (weaponUnit != null) {
                        weaponUnit.toggleSeeker(null);
                    }
                } else if (matchesKey(CYCLE_SIGHT_MODE, key, scanCode)) {
                    if (sight != null && sight.getOpticalSightType() == WeaponUnitData.OpticalSightType.CRT
                            && instance.sighted()) {
                        instance.sightMode = sight.nextSightMode(instance.sightMode);
                    }
                } else if (matchesKey(TOGGLE_WEAPON_BAY, key, scanCode)) {
                    if (weaponUnit != null) {
                        weaponUnit.toggleCurrentWeaponBay();
                    } else {
                        sendToggleHandBays(vehicle);
                    }
                } else if (matchesKey(SWITCH_AMMO, key, scanCode)) {
                    AmmoSelect.press();
                }
            } else {
                if (matchesKey(OPEN_PARACHUTE, key, scanCode) && ParachutePackItem.canOpen(player)) {
                    PacketDistributor.sendToServer(new ClientOpenParachute());
                }
            }
        } else if (action == GLFW.GLFW_RELEASE) {
            if (instance.onVehicle()) {
                if (matchesKey(FREE_CAMERA, key, scanCode)) {
                    if (instance.vehicle.isRemote()) {
                        input().uavFreeLook = !input().uavFreeLook;
                    }
                    if (!input().uavFreeLook) {
                        instance.playerLerpXRot = playerXRotO;
                        instance.playerLerpYRot = input().playerYRotO;
                        instance.playerLerpSteps = 8;
                    }
                }
            }
        }
    }

    private static void handleMagnificationChange() {
        var mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.gameMode == null || mc.screen != null) {
            return;
        }
        LocalVehiclePlayer instance = LocalVehiclePlayer.instance();
        if (instance.onVehicle() && MAGNIFICATION_CHANGE.isDown() && instance.onVehicleTickCount > 5
                && instance.sightScreenSeat()) {
            instance.switchViewType(instance.viewType == LocalVehiclePlayer.ViewType.SCOPE
                    ? LocalVehiclePlayer.ViewType.OPERATOR : LocalVehiclePlayer.ViewType.SCOPE);
            return;
        }
        if (instance.onVehicle() && MAGNIFICATION_CHANGE.isDown() && instance.onVehicleTickCount > 5
                && !StationAds.capable(instance.getWeaponUnit())
                && !instance.periscopeSeat()) {
            AbstractVehicle vehicle = instance.vehicle;
            if (instance.sightUnit() instanceof WeaponUnit weaponUnit) {
                if (instance.viewType == LocalVehiclePlayer.ViewType.SCOPE) {
                    weaponUnit.switchZoom();
                } else if (instance.lensSight()) {
                    weaponUnit.stepZoom();
                    return;
                }
            }
            if (instance.viewType == LocalVehiclePlayer.ViewType.OPERATOR
                    || instance.viewType == LocalVehiclePlayer.ViewType.THIRD_PERSON) {
                vehicle.toggleViewZoom();
            }
        }
    }

    @SubscribeEvent
    public static void checkKey(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.gameMode == null || mc.screen != null) {
            return;
        }
        LocalVehiclePlayer instance = LocalVehiclePlayer.instance();
        menuActions(player, instance);
        if (remoteOperating(player) || seatOf(player) == KeyContext.Seat.CREW
                || LocalVehiclePlayer.instance().onVehicle() && CHANGE_SEAT.isDown()) {
            // Before vanilla's keybind pass; CA binds on these keys are separate mappings.
            for (KeyMapping hotbar : mc.options.keyHotbarSlots) {
                while (hotbar.consumeClick()) {
                }
            }
            while (mc.options.keySwapOffhand.consumeClick()) {
            }
        }
        if (!remoteOperating(player)) {
            input().uavFreeLook = false;
        }
        input().freeCamera = FREE_CAMERA.isDown() || input().uavFreeLook;
        instance.tickWheel(LEFT.isDown(), RIGHT.isDown());
        if (player.getVehicle() instanceof AbstractVehicle vehicle) {
            // Before vanilla's keybind pass: F5 = SWITCH_VIEW on vehicles.
            while (mc.options.keyTogglePerspective.consumeClick()) {
                instance.switchViewType(null);
            }
            if (LEAVE_VEHICLE.isDown()) {
                send(vehicle, new VehicleCommand.Leave());
                return;
            }
            if (CHANGE_SEAT.isDown()) {
                long window = Minecraft.getInstance().getWindow().getWindow();
                for (int seatIndex = 0; seatIndex < 9; seatIndex++) {
                    int key = GLFW.GLFW_KEY_1 + seatIndex;
                    if (InputConstants.isKeyDown(window, key)) {
                        send(vehicle, new VehicleCommand.ChangeSeat(seatIndex));
                        input().seatSwitchedAt = System.currentTimeMillis();
                        return;
                    }
                }
                if (System.currentTimeMillis() - input().seatSwitchedAt > SeatCycle.DEBOUNCE_MS && instance.seat != null) {
                    int target = SeatCycle.next(instance.seat.seatIndex, vehicle.seats.size(),
                            seat -> vehicle.seats.get(seat).partUnit.getOwner() == null);
                    if (target >= 0) {
                        send(vehicle, new VehicleCommand.ChangeSeat(target));
                        input().seatSwitchedAt = System.currentTimeMillis();
                        return;
                    }
                }
            }
            if (!CHANGE_SEAT.isDown()) {
                input().seatSwitchedAt = System.currentTimeMillis();
            }
            RadarExpanded.tick(vehicle);
            while (CYCLE_DISPLAY.consumeClick()) {
                var screens = VehicleScreens.of(vehicle);
                if (screens != null) {
                    screens.cycleAimed();
                }
            }
            while (CYCLE_LOCK.consumeClick()) {
                PacketDistributor.sendToServer(
                        new VehicleLockMessage(vehicle.getId()));
            }
            while (TURN_OUT.consumeClick()) {
                AbstractVehicle.Seat partner = instance.seat == null ? null : vehicle.turnPartner(instance.seat);
                if (partner != null && partner.partUnit.getOwner() == null) {
                    send(vehicle, new VehicleCommand.ChangeSeat(partner.seatIndex));
                }
            }
            if (player.equals(vehicle.operatorChannel.get())) {
                if (instance.overload.lostControl) {
                    ControlUnit controlUnit = new ControlUnit();
                    controlUnit.xRot = 0;
                    controlUnit.yRot = input().playerYRotO;
                    sendControl(vehicle, controlUnit);
                    return;
                }
                ControlUnit controlUnit = new ControlUnit();
                controlUnit.forward = FORWARD.isDown();
                controlUnit.backward = BACKWARD.isDown();
                controlUnit.left = LEFT.isDown();
                controlUnit.right = RIGHT.isDown();
                controlUnit.up = UP.isDown();
                controlUnit.down = DOWN.isDown();
                controlUnit.leftYaw = LEFT_YAW.isDown();
                controlUnit.rightYaw = RIGHT_YAW.isDown();
                controlUnit.functionalUp = FUNCTIONAL_UP.isDown() || input().nozzleSteps > 0;
                controlUnit.functionalDown = FUNCTIONAL_DOWN.isDown() || input().nozzleSteps < 0;
                input().nozzleSteps -= Integer.signum(input().nozzleSteps);
                controlUnit.functionalLeft = FUNCTIONAL_LEFT.isDown();
                controlUnit.functionalRight = FUNCTIONAL_RIGHT.isDown();
                if (vehicle instanceof GroundVehicle ground) {
                    ground.pullAway(controlUnit);
                    controlUnit.gearRequest = ground.selectedGear;
                }
                if (instance.wheelDriver()) {
                    controlUnit.wheelSteer = true;
                    controlUnit.wheel = instance.cockpit.wheel;
                }
                instance.tickCockpitPilot();
                if (instance.cockpitPilot()) {
                    controlUnit.stick = true;
                    if (vehicle instanceof FixedWingVehicle) {
                        controlUnit.stickX = input().freeCamera ? 0 : instance.cockpit.stickX;
                        controlUnit.stickY = input().freeCamera ? 0 : instance.cockpit.stickY;
                    } else {
                        if (vehicle instanceof RotaryWingVehicle heli) {
                            instance.cockpit.takeHeli(controlUnit, heli.yRotSpeedMax, heli.xRotSpeedMax, input().freeCamera);
                        }
                        controlUnit.xRot = vehicle.getXRot();
                        controlUnit.yRot = vehicle.getYRot();
                    }
                    // Scope / third person take over steering from the course flown here.
                    controlXRotO = vehicle.getXRot();
                    controlYRotO = vehicle.getYRot();
                } else if (input().freeCamera || instance.playerLerpSteps > 0) {
                    controlUnit.xRot = controlXRotO;
                    controlUnit.yRot = controlYRotO;
                    // Q/E turns hold where they stop, not snap back to the heading free look began on.
                    controlUnit.yRotKeep = input().uavFreeLook;
                } else if (instance.viewType == LocalVehiclePlayer.ViewType.SCOPE && vehicle instanceof RotaryWingVehicle) {
                    controlUnit.xRot = 0;
                    controlUnit.yRotKeep = true;
                } else if (instance.viewType == LocalVehiclePlayer.ViewType.SCOPE && vehicle instanceof FixedWingVehicle) {
                    controlUnit.xRot = controlXRotO;
                    controlUnit.yRot = controlYRotO;
                } else {
                    Vec2 controlRot;
                    if (vehicle instanceof RotaryWingVehicle || vehicle instanceof FixedWingVehicle) {
                        controlRot = VectorUtil.vecToRot(instance.cameraDirection(LocalVehiclePlayer.CAMERA_UPWARD_ANGLE));
                    } else {
                        controlRot = VectorUtil.vecToRot(instance.cameraDirection(0));
                    }
                    controlUnit.xRot = controlRot.x;
                    controlUnit.yRot = controlRot.y;
                    controlXRotO = controlUnit.xRot;
                    controlYRotO = controlUnit.yRot;
                }
                DirectAttitude fpv = instance.directAttitude();
                if (fpv != null && !vehicle.linkLost()) {
                    // Before update(): steps the keys the frames since the last sample were led by.
                    fpv.clientStep(vehicle, instance.fpvTurnX, instance.fpvTurnY);
                }
                instance.fpvTurnX = 0;
                instance.fpvTurnY = 0;
                controlUnit.reported = fpv != null;
                controlUnit.reportedXRot = vehicle.getXRot();
                controlUnit.reportedYRot = vehicle.getYRot();
                controlUnit.reportedZRot = vehicle.getZRot();
                sendControl(vehicle, controlUnit);
            }
            BoomCraneControl.tick(vehicle, player);
            if (!input().freeCamera) {
                playerXRotO = player.getXRot();
                input().playerYRotO = player.getYRot();
            }
            handleShoot(vehicle, player);
        }
    }

    /** Unbound by default: a click may come from a menu rather than a key event. */
    private static void menuActions(LocalPlayer player, LocalVehiclePlayer instance) {
        AbstractVehicle vehicle = player.getVehicle() instanceof AbstractVehicle ridden && instance.onVehicle()
                ? ridden : null;
        while (TOGGLE_CARGO_DOOR.consumeClick()) {
            if (vehicle != null) {
                sendToggleCargoDoor(vehicle);
            }
        }
        while (PRESET_COORDINATE_INPUT.consumeClick()) {
            if (vehicle != null && instance.getWeaponUnit() != null) {
                instance.getWeaponUnit().getCurrentWeapon().ifPresent(AbstractVehicleWeapon::openCoordinateInputScreen);
            }
        }
        while (TOGGLE_AEROBATIC_SMOKE.consumeClick()) {
            if (vehicle instanceof FixedWingVehicle) {
                send(vehicle, new VehicleCommand.Smoke(AircraftConfig.smokeR().get(), AircraftConfig.smokeG().get(), AircraftConfig.smokeB().get()));
            }
        }
        while (TowKeys.TOGGLE_COUPLING.consumeClick()) {
            if (vehicle != null && !vehicle.towing.hitches.isEmpty()) {
                PacketDistributor.sendToServer(new TowCoupleMessage(vehicle.getId()));
            }
        }
    }

    @SubscribeEvent
    public static void onKey(InputEvent.MouseScrollingEvent event) {
        var mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.gameMode == null) {
            return;
        }
        if (AmmoSelect.scroll(event.getScrollDeltaY())) {
            event.setCanceled(true);
            return;
        }
        if (LocalVehiclePlayer.instance().onVehicle()) {
            AbstractVehicle vehicle = LocalVehiclePlayer.instance().vehicle;
            boolean previous = event.getScrollDeltaY() < 0;
            if (FREE_CAMERA.isDown() && LocalVehiclePlayer.instance().viewType == LocalVehiclePlayer.ViewType.THIRD_PERSON) {
                LocalVehiclePlayer.instance().chase.zoom(previous ? 1 : -1);
                event.setCanceled(true);
                return;
            }
            if (WHEEL_ADJUST.isDown() && scrollStep(vehicle, player, previous)) {
                event.setCanceled(true);
                return;
            }
            if (WHEEL_VECTOR.isDown() && vehicle instanceof FixedWingVehicle fixed && fixed.thrustUnit != null) {
                input().nozzleSteps += previous ? -1 : 1;
                event.setCanceled(true);
                return;
            }
            if (vehicle.getOwnOperatorUnit(player) instanceof WeaponUnit) {
                PacketDistributor.sendToServer(new ClientVehicleSwitchWeapon(vehicle.getId(), ClientVehicleSwitchWeapon.WeaponSwitchType.PRIMARY, previous));
                event.setCanceled(true);
                return;
            }
        }
        if (remoteOperating(player) || seatOf(player) == KeyContext.Seat.CREW) {
            event.setCanceled(true);
        }
    }

    /** Remote operator's body stays put: attack / use / pick would act with its held item. */
    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && remoteOperating(player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private static boolean remoteOperating(LocalPlayer player) {
        return player.getVehicle() instanceof AbstractVehicle ridden && ridden.isRemote();
    }

    /** Ctrl + wheel: up = flaps up / shift up, down = flaps down / shift down. False: nothing to adjust here. */
    private static boolean scrollStep(AbstractVehicle vehicle, LocalPlayer player, boolean down) {
        if (vehicle instanceof FixedWingVehicle) {
            send(vehicle, new VehicleCommand.FlapStep(down ? 1 : -1));
            return true;
        }
        if (vehicle instanceof GroundVehicle ground && ground.transmission != null) {
            if (!ground.automatic() && player.equals(vehicle.operatorChannel.get())
                    && !ground.selectGear(down ? -1 : 1)) {
                LocalVehiclePlayer.instance().sendMessage("tips.gear.reverse_moving");
            }
            return true;
        }
        return false;
    }

    private static void handleShoot(AbstractVehicle vehicle, LocalPlayer player) {
        if ((MAIN_WEAPON_SHOOT.isDown() || SECONDARY_WEAPON_SHOOT.isDown())
                && vehicle.getOwnOperatorUnit(player) instanceof WeaponUnit own && !CrewRules.mayOperate(player, own)) {
            LocalVehiclePlayer.instance().sendMessage("tips.crew.gunner_only");
            return;
        }
        if (MAIN_WEAPON_SHOOT.isDown()) {
            if (vehicle.getOwnOperatorUnit(player) instanceof WeaponUnit weaponUnit) {
                if (!CrewRules.canLoad(weaponUnit) && weaponUnit.getCurrentWeapon().map(w -> w.getRemainAmmo() == 0).orElse(false)) {
                    LocalVehiclePlayer.instance().sendMessage("tips.crew.needs_loader");
                }
                if (weaponUnit.getFiringMode() == WeaponUnitData.FiringMode.FULL_SALVO) {
                    for (AbstractVehicleWeapon<?> weapon : weaponUnit.fullSalvoWeapons) {
                        weapon.doClientShoot();
                    }
                } else {
                    weaponUnit.trigger().forEach(AbstractVehicleWeapon::doClientShoot);
                }
            } else {
                LocalVehiclePlayer.instance().sendMessage("tips.spotter");
            }
        }
        if (SECONDARY_WEAPON_SHOOT.isDown()) {
            if (vehicle.getOwnOperatorUnit(player) instanceof WeaponUnit weaponUnit) {
                weaponUnit.getCurrentSecondaryWeapon().ifPresent(w -> weaponUnit.salvo(w).forEach(AbstractVehicleWeapon::doClientShoot));
            } else {
                LocalVehiclePlayer.instance().sendMessage("tips.spotter");
            }
        }
    }

    /** The vehicle ridden went over an edge of the ground: headings held between ticks go along. */
    public static void crossed(Turn turn) {
        controlYRotO += turn.yaw();
        input().playerYRotO += turn.yaw();
    }

    private static void sendControl(AbstractVehicle vehicle, ControlUnit controlUnit) {
        if (vehicle.linkLost()) {
            controlUnit.neutral();
        }
        controlUnit.seq = input().nextSeq++;
        controlUnit.quarter = (byte) vehicle.edgeQuarter();
        vehicle.controlUnit.copyFrom(controlUnit);
        vehicle.predictInput(controlUnit);
        PacketDistributor.sendToServer(ClientVehicleMoveControl.of(vehicle.getId(), controlUnit));
    }

    private static void sendToggleCargoDoor(AbstractVehicle vehicle) {
        SwitchableUnit<?> door = vehicle.cargoDoor();
        if (door != null) {
            send(vehicle, new VehicleCommand.TogglePart(door.getIndex()));
        }
    }

    private static void sendToggleHandBays(AbstractVehicle vehicle) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponBayUnit bay && bay.handWorked()) {
                send(vehicle, new VehicleCommand.TogglePart(bay.getIndex()));
            }
        }
    }

    private static ClientInputState input() {
        return LocalVehiclePlayer.instance().input;
    }

    private static void send(AbstractVehicle vehicle, VehicleCommand command) {
        ClientVehicleCommand.send(vehicle, command);
    }

}
