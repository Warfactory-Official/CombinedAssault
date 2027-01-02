package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.ballistics.component.StationSupport;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.dynamics.Attitude;
import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.hud.HudCache;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.render.shader.OverloadHandler;
import com.wf.combinedassault.vehicle.client.VehicleKeys;
import com.wf.combinedassault.vehicle.control.*;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.WheeledVehicle;
import com.wf.combinedassault.vehicle.light.IrSightMessage;
import com.wf.combinedassault.vehicle.message.ClientStationAction;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.screen.ScreenInfo;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.client.CoordinateInputScreen;
import com.wf.combinedassault.weapon.client.StationAds;
import com.wf.combinedassault.weapon.client.StationRecoil;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.cam.api.CameraMode;
import com.wf.wflib.cam.api.client.DroneCamHud;
import com.wf.wflib.cam.api.client.ScreenSensor;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.pda.api.client.PdaClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@OnlyIn(Dist.CLIENT)
public class LocalVehiclePlayer {

    private static final LocalVehiclePlayer instance;
    public static final float CAMERA_UPWARD_ANGLE = 10;
    /** Stick deflection per mouse turn unit (vanilla turn delta; x0.15 = deg). */
    /** Mouse degrees (camera scale) for full wheel lock. */
    private static final float HEAD_RECENTRE = 0.6F;
    /** Periscope field: head yaw / pitch limits, deg. */
    private static final float PERISCOPE_UP = -10;
    private static final float PERISCOPE_DOWN = 15;
    public float cameraAimRotX;
    public float cameraAimRotY;
    public float cameraAimRotZ;
    public float cameraAimRotXO;
    public float cameraAimRotYO;
    public float cameraAimRotZO;
    /** Head turn made by the last tick, faded out over its frames; mouse turns between ticks show at once. */
    private float headEaseX;
    private float headEaseY;
    public float playerLerpSteps;
    public float playerLerpXRot;
    public float playerLerpYRot;
    public float playerLocalXRot;
    public float playerLocalYRot;
    public boolean periscopeOn;
    private int periscopeStep;
    /** FPV mouse turn since the last input sample, body frame, deg ({@link ControlUnit#turnX} axes). */
    public float fpvTurnX;
    public float fpvTurnY;
    /** Fixed-wing cockpit stick ({@link ControlUnit#stickX}/{@link ControlUnit#stickY}); recentres per tick. */
    /** Helicopter cockpit: commanded pitch / heading ({@link ControlUnit#xRot}/{@link ControlUnit#yRot}) the mouse moves. */
    /** Steering wheel lock wanted, -1..1 (+ right); {@link #wheelKeyed}: A / D moved it, recentres on release. */
    public double aimLocationDistance;
    public boolean outOfRangeFinding;
    public CameraMode sightMode = CameraMode.OPTICAL;
    private int irSightVehicle = -1;
    private boolean irSight;
    /** False right after scope entry: camera keeps the pre-scope aim direction until mouse travel clears the {@code 0.5} deg deadzone. */
    public boolean mouseTurnedAfterScope;
    /** Mouse travel since scope entry; per-event deltas at high fps / low sensitivity never reach the deadzone alone. */
    private double scopeTurnX;
    private double scopeTurnY;
    public AbstractVehicle.Seat seat;
    public boolean toLeave;
    public AbstractVehicle vehicle;
    public ViewType viewType = ViewType.THIRD_PERSON;
    /** {@link ScreenSensor} written by this view; other owners (wflib drone pilot) keep it otherwise. */
    private boolean sensing;
    /** Connected at any time of this ride: the anchor goes before the seat does. */
    private boolean connected;
    public int onVehicleTickCount;
    public final Overload overload = new Overload();
    public final CockpitInput cockpit = new CockpitInput();
    public final ChaseCamera chase = new ChaseCamera();
    public final ClientInputState input = new ClientInputState();
    static {
        instance = new LocalVehiclePlayer();
    }

    public static LocalVehiclePlayer instance() {
        return instance;
    }

    public enum ViewType {
        THIRD_PERSON, SCOPE, OPERATOR
    }

    public Player getPlayer() {
        return Minecraft.getInstance().player;
    }

    public boolean onVehicle() {
        return vehicle instanceof AbstractVehicle;
    }

    public static double renderDistance() {
        return Minecraft.getInstance().options.renderDistance().get() * 16;
    }

    public void tick() {
        ClientTracking.get().tick(getPlayer(), onVehicle() && viewType != ViewType.SCOPE ? CAMERA_UPWARD_ANGLE : 0);
        connected |= vehicle != null && vehicle.getDetachedBodyAnchor(getPlayer()) != null;
        tickOverload();
        tickLerp();
        float headX = playerLocalXRot;
        float headY = playerLocalYRot;
        tickAim();
        headEaseX = Mth.wrapDegrees(headX - playerLocalXRot);
        headEaseY = Mth.wrapDegrees(headY - playerLocalYRot);
        checkState();
    }

    /** {@link #vehicle} went over an edge of the ground, the player's own yaw already turned. */
    public void crossed(Turn turn) {
        cameraAimRotY += turn.yaw();
        cameraAimRotYO += turn.yaw();
        playerLerpYRot += turn.yaw();
        chase.mouseTurned(turn.yaw(), 0);
        overload.crossed(turn);
        InputHandler.crossed(turn);
    }

    private void tickOverload() {
        if (!VehicleConfig.common().overload()) {
            overload.reset();
            OverloadHandler.setActive(false);
            return;
        }
        boolean flying = vehicle != null && !vehicle.isRemote() && !vehicle.onGround() && !vehicle.crewReclined();
        overload.tick(VehicleConfig.common().overloadCapacityMultiplier(), PhysicsEngine.G * 400,
                flying ? vehicle.getDeltaMovement() : null,
                flying ? new Vec3(vehicle.getMainCubeOBB().obb().getAxes()[1]) : Vec3.ZERO);
        if (flying) {
            OverloadHandler.setActive(true);
        }
    }

    private void tickLerp() {
        if (playerLerpSteps > 0) {
            Player player = getPlayer();
            float dXRot = (float) (Mth.wrapDegrees(playerLerpXRot - player.getXRot()) / Math.sqrt(playerLerpSteps));
            float dYRot = (float) (Mth.wrapDegrees(playerLerpYRot - player.getYRot()) / Math.sqrt(playerLerpSteps));
            player.xRotO += dXRot;
            player.yRotO += dYRot;
            player.setXRot(player.getXRot() + dXRot);
            player.setYRot(player.getYRot() + dYRot);
            playerLerpSteps -= 1;
        }
    }

    private void tickAim() {
        if (!onVehicle()) {
            return;
        }
        AbstractVehicle vehicle = this.vehicle;
        vehicle.getPartUnits().forEach(partUnit -> {
            if (partUnit instanceof WeaponUnit weaponUnit) {
                weaponUnit.tickHit();
            }
        });
        if (Minecraft.getInstance().screen instanceof CoordinateInputScreen) {
            return;
        }
        Player player = getPlayer();
        PartUnit<?> partUnit = vehicle.getOwnOperatorUnit(player);
        if (partUnit == null) {
            return;
        }
        StationRecoil.tick(this, partUnit);
        if (partUnit instanceof WeaponUnit own) {
            own.tickZero();
            own.getSubWeaponUnits().forEach(WeaponUnit::tickZero);
        }
        cameraAimRotXO = cameraAimRotX;
        cameraAimRotYO = cameraAimRotY;
        cameraAimRotZO = cameraAimRotZ;
        DirectAttitude fpv = directAttitude();
        if (fpv != null && viewType != ViewType.SCOPE) {
            try {
                fpvCamera(fpv, partUnit);
            } finally {
                fixLerp();
            }
        } else if (gunLook()) {
            try {
                layGun((WeaponUnit) partUnit);
                Quaternionf look = new Quaternionf(vehicle.rotYXZ()).invert().mul(new Quaternionf()
                        .rotateY((float) Math.toRadians(-player.getYRot())).rotateX((float) Math.toRadians(player.getXRot())));
                Vector3f localEuler = look.getEulerAnglesYXZ(new Vector3f());
                playerLocalXRot = (float) Math.toDegrees(localEuler.x);
                playerLocalYRot = (float) Math.toDegrees(-localEuler.y);
            } catch (Exception exception) {
                exception.printStackTrace();
            } finally {
                fixLerp();
            }
        } else if (viewType == ViewType.THIRD_PERSON || viewType == ViewType.OPERATOR) {
            try {
                if (partUnit instanceof WeaponUnit weaponUnit) {
                    if ((!(input.freeCamera || playerLerpSteps > 0) || vehicle instanceof RotaryWingVehicle || vehicle.isRemote())
                            && !weaponUnit.spottedBy(player)) {
                        weaponUnit.aim(viewAimPos());
                    }
                    if (lensSight()) {
                        rangeFinding(viewAimPos());
                    }
                }
                if (cockpitLook()) {
                    Quaternionf vehicleRot = lookFrame(partUnit, 1.0F);
                    if (headRides()) {
                        // Free look released => an airframe's head recentres on the nose.
                        if (aircraftCockpit() && !input.freeCamera && (cockpitPilot() || !(partUnit instanceof WeaponUnit))) {
                            playerLocalXRot *= HEAD_RECENTRE;
                            playerLocalYRot *= HEAD_RECENTRE;
                        }
                    } else {
                        Quaternionf playerWorldRot = new Quaternionf();
                        playerWorldRot.rotateY((float) Math.toRadians(-player.getYRot()));
                        playerWorldRot.rotateX((float) Math.toRadians(player.getXRot()));
                        Quaternionf invVehicleRot = new Quaternionf(vehicleRot).invert();
                        Quaternionf localRot = invVehicleRot.mul(playerWorldRot);
                        Vector3f localEuler = new Vector3f();
                        localRot.getEulerAnglesYXZ(localEuler);
                        playerLocalXRot = (float) Math.toDegrees(localEuler.x);
                        playerLocalYRot = (float) Math.toDegrees(-localEuler.y);
                    }
                    boolean periscope = periscope();
                    vehicleRot.rotateY((float) Math.toRadians(-(periscope
                            ? Mth.clamp(playerLocalYRot, -periscopeYaw(), periscopeYaw()) : playerLocalYRot)));
                    vehicleRot.rotateX((float) Math.toRadians(periscope
                            ? Mth.clamp(playerLocalXRot, PERISCOPE_UP, PERISCOPE_DOWN) : playerLocalXRot));
                    Vector3f rot = new Vector3f();
                    if (Attitude.decompose(vehicleRot, cameraAimRotX, cameraAimRotY, cameraAimRotZ, false, rot)) {
                        cameraAimRotX = rot.x;
                        cameraAimRotY = rot.y;
                        cameraAimRotZ = rot.z;
                    }
                    if (headRides()) {
                        player.setXRot(cameraAimRotX);
                        player.setYRot(cameraAimRotY);
                    }
                } else {
                    cameraAimRotX = player.getXRot();
                    cameraAimRotY = player.getYRot();
                    cameraAimRotZ = 0;
                }
            } catch (Exception exception) {
                exception.printStackTrace();
            } finally {
                fixLerp();
            }
        } else if (viewType == ViewType.SCOPE) {
            if (sightUnit() instanceof WeaponUnit weaponUnit
                    && weaponUnit.getOpticalSightType() != WeaponUnitData.OpticalSightType.NONE) {
                try {
                    layGun(weaponUnit);
                } catch (Exception exception) {
                    exception.printStackTrace();
                } finally {
                    fixLerp();
                }
            } else {
                switchViewType(ViewType.OPERATOR);
            }
        }
    }

    private static final double MIN_SIGHT_CONVERGE_SQR = 4.0;

    /** Camera at the sight looks at the bore's hit point (parallax-free crosshair); aim from the mouse ({@link #handlePlayerTurn}) sent on. */
    private void layGun(WeaponUnit weaponUnit) {
        cameraAimWith(weaponUnit);
        Vec3 hitPosition = weaponUnit.aimHitPosition();
        Vec3 eye = cameraPosition(weaponUnit, 1.0F);
        if (eye != null && hitPosition.distanceToSqr(eye) > MIN_SIGHT_CONVERGE_SQR) {
            cameraAimAt(eye, hitPosition);
        }
        rangeFinding(hitPosition);
        if (weaponUnit.spottedBy(getPlayer())) {
            return;
        }
        ClientStationAction control = new ClientStationAction();
        control.vehicleEntityId = vehicle.getId();
        control.partUnitIndex = weaponUnit.getIndex();
        control.xAimRot = weaponUnit.getXAimRot();
        control.yAimRot = weaponUnit.getYAimRot();
        PacketDistributor.sendToServer(control);
        weaponUnit.aimAlongside(hitPosition);
    }

    /** Left vehicle => server clears the vacated seat; no message. */
    private void syncIrSight(AbstractVehicle vehicle, boolean on) {
        int id = vehicle == null ? -1 : vehicle.getId();
        if (id != irSightVehicle) {
            irSightVehicle = id;
            irSight = false;
        }
        if (vehicle != null && on != irSight) {
            irSight = on;
            PacketDistributor.sendToServer(new IrSightMessage(id, on));
        }
    }

    public void switchViewType(ViewType toViewType) {
        if (!onVehicle()) {
            return;
        }
        try {
            AbstractVehicle vehicle = this.vehicle;
            PartUnit<?> own = this.vehicle.getOwnOperatorUnit(getPlayer());
            PartUnit<?> partUnit = sightUnit() != null ? sightUnit() : own;
            if (lensUav() && (toViewType == null || toViewType == ViewType.SCOPE)) {
                // Lens = scope: SWITCH_SCOPE steps its zoom (InputHandler).
                toViewType = toViewType == null && viewType == ViewType.OPERATOR ? ViewType.THIRD_PERSON : ViewType.OPERATOR;
            }
            if (partUnit instanceof WeaponUnit weaponUnit) {
                if (toViewType == null) {
                    if (viewType == ViewType.THIRD_PERSON) {
                        if (weaponUnit.getOpticalSightType() == WeaponUnitData.OpticalSightType.NONE) {
                            toViewType = ViewType.OPERATOR;
                        } else {
                            toViewType = ViewType.SCOPE;
                        }
                    } else if (viewType == ViewType.SCOPE) {
                        toViewType = ViewType.OPERATOR;
                    } else if (viewType == ViewType.OPERATOR) {
                        toViewType = ThirdPersonRules.allows(vehicle) ? ViewType.THIRD_PERSON
                                : weaponUnit.getOpticalSightType() == WeaponUnitData.OpticalSightType.NONE
                                ? ViewType.OPERATOR : ViewType.SCOPE;
                    }
                }
                if (toViewType == ViewType.THIRD_PERSON && !ThirdPersonRules.allows(vehicle)) {
                    toViewType = ViewType.OPERATOR;
                }
                if (toViewType == ViewType.THIRD_PERSON || toViewType == ViewType.OPERATOR) {
                    thirdPersonCameraAimAt(weaponUnit.aimHitPosition(), vehicle);
                } else if (toViewType == ViewType.SCOPE) {
                    if (weaponUnit.getOpticalSightType() == WeaponUnitData.OpticalSightType.NONE) {
                        return;
                    }
                    scopeAimWeaponHit(weaponUnit);
                    cameraAimRotZ = weaponUnit.worldZRot();
                    mouseTurnedAfterScope = false;
                    scopeTurnX = 0;
                    scopeTurnY = 0;
                }
                cameraAimRotXO = cameraAimRotX;
                cameraAimRotYO = cameraAimRotY;
                cameraAimRotZO = cameraAimRotZ;
            } else {
                if (toViewType == null) {
                    if (viewType == ViewType.THIRD_PERSON) {
                        toViewType = ViewType.OPERATOR;
                    } else if (viewType == ViewType.OPERATOR) {
                        toViewType = ViewType.THIRD_PERSON;
                    }
                }
                if (toViewType == ViewType.THIRD_PERSON && !ThirdPersonRules.allows(vehicle)) {
                    toViewType = ViewType.OPERATOR;
                }
            }
            if (toViewType == ViewType.OPERATOR && viewType != ViewType.OPERATOR) {
                playerLocalXRot = vehicle.crewReclined() ? vehicle.seatedPitch(0) : 0;
                playerLocalYRot = 0;
            }
            viewType = toViewType;
        } catch (Exception exception) {
            CombinedAssault.LOGGER.error("Failed while switch view type", exception);
        }
    }

    public void toSeat(AbstractVehicle.Seat seat, AbstractVehicle vehicle) {
        boolean enter = this.seat == null && seat != null;
        if (seat != this.seat) {
            periscopeOn = false;
            periscopeStep = 0;
        }
        if (seat == null) {
            AbstractVehicle left = this.vehicle;
            boolean remote = connected;
            toLeave = false;
            clear();
            if (left != null && remote) {
                PdaClient.watch(left.getId());
            }
            return;
        }
        // Straight from one vehicle into another: the old one's passenger packet comes after the new seat.
        toLeave = false;
        this.seat = seat;
        this.vehicle = vehicle;
        if (enter) {
            // First person on boarding; off a vehicle OPERATOR would steer the on-foot camera (FirstPersonHandler).
            viewType = vehicle.boardsInThirdPerson() && ThirdPersonRules.allows(vehicle) ? ViewType.THIRD_PERSON : ViewType.OPERATOR;
        }
        if (seat.partUnit instanceof WeaponUnit weaponUnit) {
            if (viewType == ViewType.SCOPE) {
                scopeAimWeaponHit(weaponUnit);
                cameraAimRotXO = cameraAimRotX;
                cameraAimRotYO = cameraAimRotY;
                cameraAimRotZO = cameraAimRotZ;
            } else {
                Vec3 position = enter ? weaponUnit.aimHitPosition() : weaponUnit.toAimPosition();
                Vec3 cameraAnchor = vehicle.thirdPersonPosition(1.0F);
                Vec3 direction = position.subtract(cameraAnchor);
                if (direction.lengthSqr() < 1.0E-8) {
                    return;
                }
                Vec2 targetRot = VectorUtil.vecToRot(direction);
                playerLerpXRot = Mth.wrapDegrees(targetRot.x + CAMERA_UPWARD_ANGLE);
                playerLerpYRot = Mth.wrapDegrees(targetRot.y);
                playerLerpSteps = 8;
            }
        } else {
            if (vehicle.crewReclined()) {
                playerLocalXRot = vehicle.seatedPitch(0);
                playerLocalYRot = 0;
                playerLerpSteps = 0;
                return;
            }
            playerLerpXRot = vehicle.seatedPitch(getPlayer().getXRot());
            playerLerpYRot = seat.partUnit.getSeatRot();
            playerLerpSteps = 8;
        }
    }

    /** Direct-attitude mode when this player flies one; null otherwise. */
    @Nullable
    public DirectAttitude directAttitude() {
        return onVehicle() && vehicle.operatorChannel.get() == getPlayer() ? vehicle.directAttitude() : null;
    }

    /** OPERATOR: lens fixed to the body (+ uptilt). THIRD_PERSON: chase on the body's heading. */
    private void fpvCamera(DirectAttitude fpv, PartUnit<?> partUnit) {
        Quaternionf body = vehicle.rotYXZ();
        if (viewType == ViewType.OPERATOR) {
            Vector3f euler = new Vector3f();
            if (Attitude.decompose(new Quaternionf(body).rotateX((float) Math.toRadians(-fpv.cameraTilt())),
                    cameraAimRotX, cameraAimRotY, cameraAimRotZ, false, euler)) {
                cameraAimRotX = euler.x;
                cameraAimRotY = euler.y;
                cameraAimRotZ = euler.z;
            }
        } else {
            Vector3f forward = body.transform(new Vector3f(0, 0, 1));
            if (forward.x * forward.x + forward.z * forward.z > 0.04f) {
                float heading = VectorUtil.vecToRot(new Vec3(forward.x, 0, forward.z)).y;
                cameraAimRotY = cameraAimRotY + Mth.wrapDegrees(heading - cameraAimRotY);
            }
            cameraAimRotX = CAMERA_UPWARD_ANGLE;
            cameraAimRotZ = 0;
        }
        Player player = getPlayer();
        player.setXRot(cameraAimRotX);
        player.setYRot(cameraAimRotY);
        if (partUnit instanceof WeaponUnit weaponUnit) {
            weaponUnit.aim(cameraAimHit(viewType == ViewType.OPERATOR ? 0 : CAMERA_UPWARD_ANGLE));
        }
    }

    /** UAV whose OPERATOR view is its camera lens (multirotors); fixed-wing UAVs get a nose cockpit + SCOPE pod. */
    public boolean lensUav() {
        return vehicle != null && vehicle.isRemote() && !(vehicle instanceof FixedWingVehicle);
    }

    /** {@link #lensUav} OPERATOR through a sight: world-stabilised gimbal lens with the scope's zoom, modes, reticle, range. */
    public boolean lensSight() {
        return viewType == ViewType.OPERATOR && lensUav() && getWeaponUnit() instanceof WeaponUnit unit
                && unit.getOpticalSightType() != WeaponUnitData.OpticalSightType.NONE;
    }

    /** Looking through a sight: SCOPE, or {@link #lensSight}. */
    public boolean sighted() {
        return viewType == ViewType.SCOPE || lensSight();
    }

    public boolean periscopeSeat() {
        return seat != null && seat.partUnit.getData().hasPeriscope();
    }

    /** Sight unit has a {@code sight} screen: magnification key toggles OPERATOR <-> SCOPE, scope key zooms. */
    public boolean sightScreenSeat() {
        WeaponUnit sight = sightUnit();
        return sight != null && vehicle != null && vehicle.screens.values().stream().flatMap(s -> s.pages().stream())
                .anyMatch(s -> s.kind == ScreenInfo.Kind.SIGHT && s.scopeToggle
                        && sight.getId().equals(s.part));
    }

    /** OPERATOR through the seat's periscope; magnification key toggles, seat change resets. Unusable (too deep, optics broken) => the seat's own view. */
    public boolean periscope() {
        return viewType == ViewType.OPERATOR && periscopeOn && periscopeSeat() && periscopeUsable();
    }

    private boolean periscopeUsable() {
        Float depth = seat.partUnit.getData().getPeriscopeDepth();
        if (depth != null && vehicle instanceof ShipVehicle ship && ship.depth() > depth) {
            return false;
        }
        for (HudCache.SystemCell cell : HudCache.systems(vehicle)) {
            if (cell.cell().kind() == ComponentKind.OPTICS && cell.cell().failed()) {
                return false;
            }
        }
        return true;
    }

    private float periscopeYaw() {
        return seat.partUnit.getData().getPeriscopeYaw();
    }

    public float periscopeMagnification() {
        float[] zoom = seat.partUnit.getData().getPeriscopeZoom();
        return zoom[periscopeStep % zoom.length];
    }

    public void stepPeriscopeZoom() {
        periscopeStep = (periscopeStep + 1) % seat.partUnit.getData().getPeriscopeZoom().length;
    }

    /** OPERATOR look relative to the hull; {@link #lensUav} OPERATOR = lens camera, world-frame look like third person. */
    public boolean cockpitLook() {
        return viewType == ViewType.OPERATOR && !lensUav();
    }

    /** OPERATOR at an own traversing station outside free look: head bound to the barrel, mouse lays the gun as SCOPE. */
    public boolean gunLook() {
        // Aircraft head is playerLocal-led => no player-rot lerp back; snaps.
        return cockpitLook() && !input.freeCamera && (playerLerpSteps == 0 || aircraftCockpit()) && !periscope() && !cockpitPilot()
                && directAttitude() == null && vehicle.getOwnOperatorUnit(getPlayer()) instanceof WeaponUnit unit
                && !unit.indirectFire().isIndirect() && (unit.yRotMax > unit.yRotMin || unit.xRotMax > unit.xRotMin);
    }

    /** Aircraft OPERATOR, or {@link #wheelDriver}: head fixed in the hull, mouse turns it only in free look. */
    public boolean aircraftCockpit() {
        return cockpitLook() && (vehicle instanceof FixedWingVehicle || vehicle instanceof RotaryWingVehicle && !vehicle.isRemote())
                && directAttitude() == null || wheelDriver();
    }

    /** Look kept relative to the hull, not to the world. */
    private boolean headRides() {
        return aircraftCockpit() || vehicle != null && cockpitLook() && vehicle.crewReclined();
    }

    /** Wheeled driver in the cockpit view, no weapon at the seat: mouse X = steering wheel outside free look. */
    public boolean wheelDriver() {
        return cockpitLook() && vehicle instanceof WheeledVehicle && vehicle.operatorChannel.get() == getPlayer()
                && !periscope() && !(vehicle.getOwnOperatorUnit(getPlayer()) instanceof WeaponUnit);
    }

    public void tickWheel(boolean left, boolean right) {
        boolean seated = vehicle instanceof WheeledVehicle && getPlayer() != null && getPlayer().equals(vehicle.getDriver());
        float lock = 0;
        float step = 0;
        if (seated) {
            WheeledVehicle wheeled = (WheeledVehicle) vehicle;
            lock = Math.abs(Mth.lerp(0.5F, wheeled.turnAngleO, wheeled.turnAngle)) / wheeled.maxTurn;
            step = wheeled.turnStep / wheeled.maxTurn;
        }
        cockpit.tickWheel(left, right, seated, seated && wheelDriver(), lock, step);
    }

    /** Wheel lock shown, -1..1 (+ right), from the hull's actual steering. */
    public float wheelShown(float partialTick) {
        return vehicle instanceof WheeledVehicle wheeled
                ? Mth.clamp(Mth.lerp(partialTick, wheeled.turnAngleO, wheeled.turnAngle) / wheeled.maxTurn, -1, 1) : 0;
    }

    /** {@link #aircraftCockpit} as the pilot: mouse = stick (fixed wing) or turn rate (helicopter) outside free look. */
    public boolean cockpitPilot() {
        return aircraftCockpit() && vehicle.operatorChannel.get() == getPlayer();
    }

    public void tickCockpitPilot() {
        cockpit.tickPilot(cockpitPilot());
    }

    public boolean handlePlayerTurn(double pYRot, double pXRot) {
        if (pYRot == 0 && pXRot == 0) {
            return false;
        }
        Player player = getPlayer();
        if (!onVehicle()) {
            return false;
        }
        if (viewType != ViewType.SCOPE && directAttitude() != null) {
            fpvTurnX += (float) (pXRot * 0.15F);
            fpvTurnY += (float) (pYRot * 0.15F);
            return true;
        }
        if (wheelDriver() && !input.freeCamera) {
            cockpit.wheelMouse(pYRot);
            return true;
        }
        if (cockpitPilot() && !input.freeCamera) {
            if (vehicle instanceof FixedWingVehicle) {
                cockpit.stickMouse(pYRot, pXRot);
            } else {
                cockpit.heliMouse(pYRot, pXRot);
            }
            return true;
        }
        if (viewType == ViewType.THIRD_PERSON || viewType == ViewType.OPERATOR && !cockpitLook()) {
            if ((player.getXRot() > 85 && pXRot > 0) || (player.getXRot() < -85 && pXRot < 0)) {
                pYRot += Math.abs(pXRot) * (pYRot > 0 ? 1 : -1);
                pXRot = 0;
            }
        } else if (viewType == ViewType.OPERATOR && !gunLook()) {
            if (playerLocalXRot >= 60 && pXRot > 0) {
                pXRot = 0;
            } else if (playerLocalXRot <= -60 && pXRot < 0) {
                pXRot = 0;
            }
        }
        AbstractVehicle vehicle = this.vehicle;
        if (sightUnit() instanceof WeaponUnit weaponUnit) {
            boolean scope = viewType == LocalVehiclePlayer.ViewType.SCOPE;
            if (scope || gunLook()) {
                if (weaponUnit.spottedBy(player)) {
                    return true;
                }
                if (scope && !mouseTurnedAfterScope) {
                    scopeTurnX += pXRot;
                    scopeTurnY += pYRot;
                }
                if (scope && !mouseTurnedAfterScope && (Math.abs(scopeTurnX) >= 0.5 || Math.abs(scopeTurnY) >= 0.5)) {
                    weaponUnit.setXAimRot(weaponUnit.getXRot());
                    weaponUnit.setYAimRot(weaponUnit.getYRot());
                    mouseTurnedAfterScope = true;
                }
                if (scope && !mouseTurnedAfterScope) {
                    return true;
                }
                if (weaponUnit.getFocusLockPos() != null) {
                    AimContext aimContext = weaponUnit.aimContext();
                    Vec3 start = weaponUnit.worldCurrentBoltPosition();
                    Vec3 end = start.add(VectorUtil
                            .rotToVec((float) (aimContext.direction.x + pXRot * 0.33f), (float) (aimContext.direction.y + pYRot * 0.33f))
                            .normalize()
                            .scale(1024));
                    weaponUnit.setFocusLockPos(VectorUtil.hitPosition(vehicle, start, end));
                    return true;
                }
                float turn = 0.15f / StationAds.turnDivisor(weaponUnit, Minecraft.getInstance().options.fov().get());
                pXRot *= turn;
                pYRot *= turn;
                float vx = scopeAimSensitivity(weaponUnit.getXRotSpeed(), weaponUnit.getXAimRot() - weaponUnit.getXRot());
                if ((pXRot > 0 && weaponUnit.getXAimRot() < weaponUnit.xRotMax - weaponUnit.xSelfRot) || (pXRot < 0 && weaponUnit.getXAimRot() > weaponUnit.xRotMin - weaponUnit.xSelfRot)) {
                    float rx = (float) (weaponUnit.getXAimRot() + pXRot * vx);
                    if (rx > 180) {
                        rx = -180 + (rx - 180);
                    } else if (rx < -180) {
                        rx = 180 + (rx + 180);
                    }
                    weaponUnit.setXAimRot(rx);
                }
                float vy = scopeAimSensitivity(weaponUnit.getYRotSpeed(), weaponUnit.getYAimRot() - weaponUnit.getYRot());
                if ((pYRot > 0 && weaponUnit.getYAimRot() < weaponUnit.yRotMax - weaponUnit.ySelfRot) || (pYRot < 0 && weaponUnit.getYAimRot() > weaponUnit.yRotMin - weaponUnit.ySelfRot)) {
                    float ry = (float) (weaponUnit.getYAimRot() + pYRot * vy);
                    if (ry > 180) {
                        ry = -180 + (ry - 180);
                    } else if (ry < -180) {
                        ry = 180 + (ry + 180);
                    }
                    weaponUnit.setYAimRot(ry);
                }
                weaponUnit.updateWorldAimVec();
                return true;
            }
        }
        float zoom = lensSight() ? getWeaponUnit().getZoom() : periscope() ? periscopeMagnification() : 1;
        float fX = (float) (pXRot * 0.15F / zoom);
        float fY = (float) (pYRot * 0.15F / zoom);
        playerLerpXRot += fX;
        playerLerpYRot += fY;
        Quaternionf rot;
        if (cockpitLook()) {
            playerLocalYRot = Mth.wrapDegrees(playerLocalYRot + fY);
            playerLocalXRot = Mth.wrapDegrees(playerLocalXRot + fX);
            rot = lookFrame(vehicle.getOwnOperatorUnit(player), 1.0F);
            rot.rotateY((float) Math.toRadians(-playerLocalYRot));
            rot.rotateX((float) Math.toRadians(playerLocalXRot));
        } else {
            rot = new Quaternionf();
            rot.rotateY((float) Math.toRadians(-player.getYRot() - fY));
            rot.rotateX((float) Math.toRadians(player.getXRot() + fX));
        }
        Vector3f euler = new Vector3f();
        rot.getEulerAnglesYXZ(euler);
        float xRot = (float) Math.toDegrees(euler.x);
        float yRot = (float) Math.toDegrees(-euler.y);
        player.xRotO += xRot - player.getXRot();
        player.yRotO += yRot - player.getYRot();
        player.setXRot(xRot);
        player.setYRot(yRot);
        vehicle.onPassengerTurned(player);
        return true;
    }

    private float scopeAimSensitivity(float rotationSpeed, float rotationError) {
        if (rotationSpeed <= 0) {
            return 0;
        }
        float effectiveSpeed = Math.max(rotationSpeed, 1);
        float trackingTime = Mth.abs(Mth.wrapDegrees(rotationError)) / effectiveSpeed;
        return Math.min(effectiveSpeed / 16, effectiveSpeed / Math.max(trackingTime * 10, 1));
    }

    public void scopeAimWeaponHit(WeaponUnit weaponUnit) {
        Vec3 hitPosition = weaponUnit.aimHitPosition();
        Vec3 cameraPosition = weaponUnit.getOpticalSightType() != WeaponUnitData.OpticalSightType.OPERATOR
                ? weaponUnit.worldOpticalSightPosition(1.0F)
                : weaponUnit.worldOwnerViewPosition(1.0F);
        cameraAimAt(cameraPosition, hitPosition);
    }

    public void cameraAimAt(Vec3 cameraPosition, Vec3 worldPos) {
        if (cameraPosition != null && worldPos != null) {
            Vec2 rot = VectorUtil.vecToRot(worldPos.subtract(cameraPosition));
            cameraAimRotX = rot.x;
            cameraAimRotY = rot.y;
            getPlayer().setXRot(rot.x);
            getPlayer().setYRot(rot.y);
        }
    }

    public void thirdPersonCameraAimAt(Vec3 worldPos, AbstractVehicle vehicle) {
        Vec3 cameraAnchor = vehicle.thirdPersonPosition(1.0F);
        Vec3 direction = worldPos.subtract(cameraAnchor);
        if (direction.lengthSqr() < 1.0E-8) {
            return;
        }
        Vec2 targetRot = VectorUtil.vecToRot(direction);
        cameraAimRotX = Mth.wrapDegrees(targetRot.x + CAMERA_UPWARD_ANGLE);
        cameraAimRotY = Mth.wrapDegrees(targetRot.y);
        cameraAimRotZ = 0;
        getPlayer().setXRot(cameraAimRotX);
        getPlayer().setYRot(cameraAimRotY);
    }

    public Vec3 cameraAimHit(float xRot) {
        return aimHit(cameraDirection(xRot));
    }

    /** {@link #viewAimPos} as the last frame drew it: third person leads the ticked aim by the mouse. */
    public Vec3 shownAimPos() {
        return viewType == ViewType.THIRD_PERSON && directAttitude() == null
                ? aimHit(direction(chaseRotation(), CAMERA_UPWARD_ANGLE)) : viewAimPos();
    }

    private Vec3 aimHit(Vec3 direction) {
        Vec3 start = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 end = start.add(direction.scale(renderDistance()));
        return VectorUtil.hitPosition(getPlayer(), start, end);
    }

    public void cameraAimWith(WeaponUnit weaponUnit) {
        Vec2 rot = weaponUnit.worldRot(weaponUnit.getXRot() + weaponUnit.xBarrelSelfRot + weaponUnit.zeroElevation(),
                weaponUnit.getYRot() + weaponUnit.yBarrelSelfRot);
        cameraAimRotX = rot.x;
        cameraAimRotY = rot.y;
        cameraAimRotZ = weaponUnit.worldZRot();
        getPlayer().setXRot(rot.x);
        getPlayer().setYRot(rot.y);
    }

    public Vec3 cameraDirection(float upward) {
        return direction(cameraRotation(), upward);
    }

    private static Vec3 direction(Quaternionf rotation, float upward) {
        return new Vec3(rotation.rotateX((float) Math.toRadians(-upward)).transform(new Vector3f(0, 0, 1)));
    }

    public Quaternionf cameraRotation() {
        return new Quaternionf()
                .rotateY((float) Math.toRadians(-cameraAimRotY))
                .rotateX((float) Math.toRadians(cameraAimRotX))
                .rotateZ((float) Math.toRadians(cameraAimRotZ));
    }

    /** Render camera; FPV lens per frame from the led attitude, else the ticked aim slerped. */
    public Quaternionf frameCameraRotation(float partialTick) {
        DirectAttitude fpv = directAttitude();
        if (fpv == null && viewType == ViewType.THIRD_PERSON) {
            chase.look(getPlayer().getYRot(), getPlayer().getXRot(), onVehicleTickCount, partialTick);
            return chaseRotation();
        }
        chase.release();
        if (fpv != null && viewType == ViewType.OPERATOR) {
            return vehicle.rotYXZ(partialTick).rotateX((float) Math.toRadians(-fpv.cameraTilt()));
        }
        if (headRides() && !periscope() && seat.partUnit != null) {
            return lookFrame(seat.partUnit, partialTick)
                    .rotateY((float) Math.toRadians(-playerLocalYRot - headEaseY * (1 - partialTick)))
                    .rotateX((float) Math.toRadians(playerLocalXRot + headEaseX * (1 - partialTick)));
        }
        return cameraRotationO().slerp(cameraRotation(), partialTick);
    }

    private Quaternionf chaseRotation() {
        return new Quaternionf().rotateY((float) Math.toRadians(-chase.yaw())).rotateX((float) Math.toRadians(chase.pitch()));
    }

    /** What playerLocalXRot / playerLocalYRot are relative to. */
    private Quaternionf lookFrame(@Nullable PartUnit<?> seat, float partialTick) {
        return seat == null || seat instanceof WeaponUnit ? vehicle.rotYXZ(partialTick) : seat.rideRotation(partialTick);
    }

    public Quaternionf cameraRotationO() {
        return new Quaternionf()
                .rotateY((float) Math.toRadians(-cameraAimRotYO))
                .rotateX((float) Math.toRadians(cameraAimRotXO))
                .rotateZ((float) Math.toRadians(cameraAimRotZO));
    }

    public Vec3 cameraPosition(PartUnit<?> operatorUnit, float partialTick) {
        Vec3 position;
        if (viewType == LocalVehiclePlayer.ViewType.SCOPE && sightUnit() instanceof WeaponUnit weaponUnit) {
            Vec3 eye = StationAds.eye(weaponUnit, partialTick);
            position = eye != null ? eye : weaponUnit.getOpticalSightType() != WeaponUnitData.OpticalSightType.OPERATOR ?
                    weaponUnit.worldOpticalSightPosition(partialTick) : weaponUnit.worldOwnerViewPosition(partialTick);
        } else if (viewType == LocalVehiclePlayer.ViewType.OPERATOR && lensUav()
                && operatorUnit instanceof WeaponUnit weaponUnit
                && weaponUnit.getOpticalSightType() != WeaponUnitData.OpticalSightType.NONE) {
            position = weaponUnit.worldOpticalSightPosition(partialTick);
        } else if (viewType == LocalVehiclePlayer.ViewType.OPERATOR) {
            position = periscope() ? operatorUnit.worldPeriscopePosition(partialTick)
                    : operatorUnit.worldOwnerViewPosition(partialTick);
        } else if (viewType == LocalVehiclePlayer.ViewType.THIRD_PERSON) {
            position = vehicle.thirdPersonPosition(partialTick, chase.anchor(vehicle.thirdPersonOffset(), System.nanoTime()));
        } else {
            position = vehicle.position().add(0, vehicle.getBoundingBox().getYsize() + getPlayer().getEyeHeight(), 0);
        }
        return position;
    }

    private void fixLerp() {
        if (Math.abs(cameraAimRotX - cameraAimRotXO) > 180) {
            cameraAimRotXO += cameraAimRotXO < 0 ? 360f : -360f;
        }
        if (Math.abs(cameraAimRotY - cameraAimRotYO) > 180) {
            cameraAimRotYO += cameraAimRotYO < 0 ? 360f : -360f;
        }
        if (Math.abs(cameraAimRotZ - cameraAimRotZO) > 180) {
            cameraAimRotZO += cameraAimRotZO < 0 ? 360f : -360f;
        }
    }

    public void checkState() {
        if (onVehicle()) {
            onVehicleTickCount += 1;
            if (!ThirdPersonRules.allows(vehicle) && viewType == ViewType.THIRD_PERSON) {
                switchViewType(ViewType.OPERATOR);
            }
            // Views are viewType's; F5 cycles them (InputHandler).
            Options options = Minecraft.getInstance().options;
            if (!options.getCameraType().isFirstPerson()) {
                options.setCameraType(CameraType.FIRST_PERSON);
            }
        } else {
            viewType = ViewType.THIRD_PERSON;
            onVehicleTickCount = 0;
        }
        Player player = getPlayer();
        AbstractVehicle vehicle = this.vehicle;
        WeaponUnit weaponUnit = vehicle != null ? sightUnit() : null;
        boolean ir = false;
        float link = vehicle != null && vehicle.isRemote() ? vehicle.link() : 1.0f;
        if (vehicle != null && vehicle.isRemote()) {
            DroneCamHud.pilot(link, VehicleKeys.LEAVE_VEHICLE, input.uavFreeLook);
        }
        if (sighted() && weaponUnit != null
                && weaponUnit.getOpticalSightType() == WeaponUnitData.OpticalSightType.CRT) {
            ir = sightMode == CameraMode.IR && weaponUnit.fitted(sightMode);
            ScreenSensor.set(weaponUnit.fitted(sightMode) ? sightMode : CameraMode.OPTICAL,
                    Math.min(link, StationSupport.sensor(weaponUnit)));
            sensing = true;
        } else if (vehicle != null && vehicle.isRemote() && viewType != ViewType.THIRD_PERSON) {
            ScreenSensor.set(CameraMode.OPTICAL, link);
            sensing = true;
        } else if (sensing) {
            ScreenSensor.set(null, 1.0f);
            sensing = false;
        }
        syncIrSight(vehicle, ir);
        if (OverloadHandler.isActive()) {
            if (vehicle == null) {
                OverloadHandler.setActive(false);
            }
        }
        ClientTracking.get().prune(player);
    }

    public void clear() {
        seat = null;
        connected = false;
        periscopeOn = false;
        periscopeStep = 0;
        vehicle = null;
        ClientTracking.get().clear();
        input.reset();
        chase.release();
        if (sensing) {
            ScreenSensor.set(null, 1.0f);
            sensing = false;
        }
        OverloadHandler.setActive(false);
    }

    public Vec3 freeAimPos() {
        return cameraAimHit(CAMERA_UPWARD_ANGLE);
    }

    /** Where the view points the gun: barrel line in SCOPE / {@link #gunLook}, boresight in {@link #lensSight}, else the free aim. */
    public Vec3 viewAimPos() {
        return viewType == ViewType.SCOPE || gunLook() || lensSight() ? scopeAimPos() : freeAimPos();
    }

    public Vec3 scopeAimPos() {
        return cameraAimHit(0);
    }

    public void rangeFinding(Vec3 worldPos) {
        double renderDistance = renderDistance();
        double aimLocationDistance = viewOrigin().distanceTo(worldPos);
        this.outOfRangeFinding = aimLocationDistance > renderDistance;
        this.aimLocationDistance = Math.min(aimLocationDistance, renderDistance);
    }

    public Vec3 viewOrigin() {
        AbstractVehicle vehicle = this.vehicle;
        if (vehicle != null && vehicle.getDetachedBodyAnchor(getPlayer()) != null) {
            return vehicle.position();
        }
        return getPlayer().position();
    }

    /** Own weapon, else the sight the own seat spots through ({@code sensor}). */
    @Nullable
    public WeaponUnit sightUnit() {
        PartUnit<?> own = vehicle == null ? null : vehicle.getOwnOperatorUnit(getPlayer());
        return own instanceof WeaponUnit unit ? unit : own == null ? null : own.sensorUnit();
    }

    /** Seat looks through another station's {@code sensor}; fires nothing. */
    public boolean spotting() {
        PartUnit<?> own = vehicle == null ? null : vehicle.getOwnOperatorUnit(getPlayer());
        return own != null && !(own instanceof WeaponUnit) && own.sensorUnit() != null;
    }

    public WeaponUnit getWeaponUnit() {
        if (getPlayer().getVehicle() instanceof AbstractVehicle vehicle) {
            if (vehicle.getOwnOperatorUnit(getPlayer()) instanceof WeaponUnit weaponUnit) {
                return weaponUnit;
            }
        }
        return null;
    }

    public void sendMessage(String message) {
        getPlayer().displayClientMessage(Component.translatable(message), true);
    }

}
