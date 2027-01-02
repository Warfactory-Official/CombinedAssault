package com.wf.combinedassault.vehicle.entity;

import org.joml.Quaternionf;
import org.joml.Matrix3f;
import org.joml.Quaterniondc;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.core.api.SpaceCrosser;
import com.wf.combinedassault.radar.RadarUnit;
import com.wf.combinedassault.replay.ReplayHost;
import com.wf.combinedassault.vehicle.VehicleNetwork;
import com.wf.combinedassault.ballistics.fire.VehicleFire;
import com.wf.combinedassault.ballistics.fire.FireContacts;
import com.wf.combinedassault.ballistics.BallisticsContent;
import com.wf.combinedassault.service.ServiceBay;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.ballistics.hit.NodeRole;
import com.wf.combinedassault.ballistics.DamageSystem;
import com.wf.combinedassault.ballistics.VehicleBlastResolver;
import com.wf.combinedassault.ballistics.VehicleExplosion;
import com.wf.combinedassault.ballistics.addon.AddonArmorLayer;
import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.ComponentState;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.ballistics.hit.ClipRig;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.ballistics.message.ServerAddonArmorSync;
import com.wf.combinedassault.ballistics.pojo.DefenseStats;
import com.wf.combinedassault.ballistics.spall.Spall;
import com.wf.combinedassault.camo.CamoLayer;
import com.wf.combinedassault.camo.message.ServerCamoAction;
import com.wf.combinedassault.camo.message.ServerCamoSync;
import com.wf.combinedassault.camo.pojo.CamoAction;
import com.wf.combinedassault.cargo.CargoHold;
import com.wf.combinedassault.cargo.CargoMass;
import com.wf.combinedassault.cargo.CargoParachuteItem;
import com.wf.combinedassault.cargo.VehicleParachute;
import com.wf.combinedassault.crane.BoomCrane;
import com.wf.combinedassault.crane.BoomCraneData;
import com.wf.combinedassault.crane.BoomCraneState;
import com.wf.combinedassault.deck.DeckCarry;
import com.wf.combinedassault.deck.HarnessCarrier;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.deck.pojo.MountZoneInfo;
import com.wf.combinedassault.dynamics.*;
import com.wf.combinedassault.dynamics.part.ClipFrames;
import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.dynamics.structure.VehicleStructOBBs;
import com.wf.combinedassault.energy.*;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.naval.trial.TrialProfile;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.VehicleRenames;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.props.part.DecorationUnit;
import com.wf.combinedassault.radar.WarningReceiver;
import com.wf.combinedassault.render.gem.VehicleShards;
import com.wf.combinedassault.render.model.VehicleModel;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.render.particle.BulletHoleParticle;
import com.wf.combinedassault.tow.*;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.OversizedVehicles;
import com.wf.combinedassault.vehicle.VehicleConfig;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.audio.VehicleAudio;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.collision.VehicleBody;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.control.DirectAttitude;
import com.wf.combinedassault.vehicle.control.OperatorChannel;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.event.VehicleAttackEvent;
import com.wf.combinedassault.vehicle.event.VehicleMoveEvent;
import com.wf.combinedassault.vehicle.interact.Interaction;
import com.wf.combinedassault.vehicle.item.VehicleItem;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.light.VehicleLight;
import com.wf.combinedassault.vehicle.lock.VehicleBreach;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.message.ServerVehicleChangeDisplay;
import com.wf.combinedassault.vehicle.message.ServerVehicleSeatsChange;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.*;
import com.wf.combinedassault.vehicle.pojo.MountableInfo;
import com.wf.combinedassault.vehicle.pojo.ViewInfo;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.combinedassault.vehicle.remote.RemoteRole;
import com.wf.combinedassault.vehicle.remote.RemoteRoles;
import com.wf.combinedassault.vehicle.screen.ScreenInfo;
import com.wf.combinedassault.vehicle.util.ParticleUtil;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.kit.Hardpoints;
import com.wf.combinedassault.weapon.kit.Loadouts;
import com.wf.combinedassault.weapon.ordnance.GuidedRounds;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.combinedassault.weapon.pojo.LoadoutInfo;
import com.wf.wflib.armor.api.hull.*;
import com.wf.wflib.audio.api.EngineSound;
import com.wf.wflib.cam.api.Datalink;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.EdgeConvoy;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.drone.api.DroneNetBlock;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.BlastTarget;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.geom.api.OBBEntity;
import com.wf.wflib.laser.api.LaserTarget;
import com.wf.wflib.missile.api.BeamSource;
import com.wf.wflib.missile.api.InterceptTarget;
import com.wf.wflib.missile.api.TargetIlluminator;
import com.wf.wflib.physics.api.*;
import com.wf.wflib.probe.api.ProbeJobs;
import com.wf.wflib.radio.api.RadioCarrier;
import com.wf.wflib.radio.api.RadioVoice;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.recon.api.Telemetry;
import com.wf.wflib.recon.api.TelemetryReporter;
import com.wf.wflib.sim.api.SimTargets;
import com.wf.wflib.stream.api.DetachedAnchors;
import com.wf.wflib.stream.api.DetachedBodyHost;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.*;
import org.joml.Math;

import java.util.*;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

public abstract class AbstractVehicle extends ContainerCraft
        implements RemoteTickEntity, OBBEntity, ICustomVehicle, IEntityWithComplexSpawn, DetachedBodyHost,
        HarnessCarrier, DeckBody, Predictable<ControlUnit>, TargetIlluminator, BeamSource,
        TelemetryReporter, InterceptTarget, LaserTarget,
        RadioCarrier, HullBody, BlastTarget, EdgeConvoy, SpaceCrosser {

    public static final double REACH = 8;
    public static final EntityDataAccessor<Float> X_ROT = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> Y_ROT = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> Z_ROT = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> ENERGY = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** kg of fitted parts/payload ({@link PartUnit#mass}, addon armour); synced so prediction agrees. */
    public static final EntityDataAccessor<Float> PART_MASS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** Physics kg of hold items + stowed vehicles; synced so prediction agrees. */
    public static final EntityDataAccessor<Float> CARGO_MASS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** UAV datalink to its remote pilot, 0..1 (wflib {@link Datalink}); 1 with no remote pilot. */
    public static final EntityDataAccessor<Float> LINK = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** Index into the data's {@code loadouts}; -1 = none chosen yet. */
    public static final EntityDataAccessor<Integer> LOADOUT = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Float> POWER = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** wflib radio station; "" = off. */
    public static final EntityDataAccessor<String> RADIO = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.STRING);
    /** Registry id of the fluid in the tank, or empty. Synced so the fuel gauge can name it. */
    public static final EntityDataAccessor<String> FUEL = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Float> ENGINE_SPEED = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Boolean> ENGINE_ON = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Boolean> DESTROYED = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.BOOLEAN);
    /** {@link #killPoint}; NaN = none. */
    private static final EntityDataAccessor<Vector3f> KILL_POINT = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.VECTOR3);
    /** {@link VehicleLight.Kind#bit()} set => that group on. */
    public static final EntityDataAccessor<Byte> LIGHTS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.BYTE);
    /** Bit = seat index whose sight is in IR (own illuminator). Not saved; seat changing hands cleared. */
    public static final EntityDataAccessor<Integer> IR_SIGHTS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /** {@link HullComponents#toSync()}: pool health by id, for the HUD and probe. */
    public static final EntityDataAccessor<CompoundTag> SYSTEMS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    public static final EntityDataAccessor<CompoundTag> ARMOR_WEAR = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    public static final EntityDataAccessor<CompoundTag> PLATE_WEAR = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    public static final EntityDataAccessor<CompoundTag> DETACHED_ANCHORS = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    /** Stowed cargo as drawn: {@code v} = [{m: model, p: local pos, q: local rotation}]. */
    public static final EntityDataAccessor<CompoundTag> CARGO_VIEW = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    public static final EntityDataAccessor<Boolean> PARACHUTE_DEPLOYED = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.BOOLEAN);
    /**
     * Carrier id this vehicle is asleep on, or -1. Synced: else client interpolates a parked
     * aircraft and its ship separately => visual drift.
     */
    public static final EntityDataAccessor<Integer> HARNESS_CARRIER = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /**
     * Carrier id holding this vehicle's deck while awake, or -1. Synced: client must place this
     * vehicle in one step against a hull reporting every tick, or lag reads as sliding on deck.
     */
    public static final EntityDataAccessor<Integer> DECK_CARRIER = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /**
     * Pose in the harness/deck carrier's deck frame (pivot-relative), server-written. Client placing from the two
     * entities' reported poses jumped one tick of carrier travel whenever their updates landed in different ticks.
     */
    public static final EntityDataAccessor<Vector3f> DECK_LOCAL = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.VECTOR3);
    public static final EntityDataAccessor<Quaternionf> DECK_LOCAL_ROTATION = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.QUATERNION);
    /**
     * Vehicle towing this one, entity id, or -1. Synced: client draws the coupling and needs to
     * know one exists; the solve stays server-side.
     */
    public static final EntityDataAccessor<Integer> TOW_TRACTOR = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /** Which of the tractor's hitches, and which kind of coupling: {@code index * TowMode.COUNT + mode}, or -1. */
    public static final EntityDataAccessor<Integer> TOW_HITCH = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /** Rope paid out by the tractor, blocks. */
    public static final EntityDataAccessor<Float> TOW_CABLE = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    /** Entity id of the player holding this vehicle's loose tow rope, -1 = none ({@code TowRope}). */
    public static final EntityDataAccessor<Integer> ROPE_HOLDER = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /** Index into {@code towing.hitches} of the held rope's hitch. */
    public static final EntityDataAccessor<Integer> ROPE_HITCH = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    /** Fuel hose this vehicle's cargo tank pays out; empty = none ({@code FuelHose}). */
    public static final EntityDataAccessor<CompoundTag> HOSE = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    /** Entity id of the tanker plugged into this vehicle, -1 = none. */
    /** {@link VehicleCargoTank#save} of the cargo tank, for the probe panels. */
    public static final EntityDataAccessor<CompoundTag> CARGO = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.COMPOUND_TAG);
    /** {@link VehicleFire#burn}, 0..1; 0 = not burning. */
    public static final EntityDataAccessor<Float> BURN = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Integer> HOSE_IN = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Byte> LOCK_MODE = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Optional<UUID>> LOCK_OWNER = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.OPTIONAL_UUID);
    public static final EntityDataAccessor<Optional<UUID>> LOCK_FACTION = SynchedEntityData.defineId(AbstractVehicle.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final String DETACHED_ANCHORS_TAG = "DetachedAnchors";
    protected ResourceLocation vehicleId;
    protected ResourceLocation displayId;
    private Component name;
    public final ControlUnit controlUnit;
    public final OperatorChannel operatorChannel;
    public List<Seat> seats;
    /** Server: passenger id that set each {@link #IR_SIGHTS} bit. */
    private final Int2IntMap irSightOwners = new Int2IntOpenHashMap();
    protected final List<PartUnit<?>> partUnits;
    protected Map<String, PartUnit<?>> partUnitMap;
    protected final List<SuspensionUnit<?>> suspensionUnits;
    protected final Map<String, DecorationUnit> decorationUnits;
    protected final CamoLayer camoLayer = new CamoLayer();
    protected final AddonArmorLayer addonArmor = new AddonArmorLayer();
    @OnlyIn(Dist.CLIENT)
    private HashSet<BulletHoleParticle> bulletHoleParticles;
    protected ViewInfo viewInfo;
    protected boolean viewZoomed;
    public EnergyInfo energyInfo;
    public DefenseStats defenseStats;
    public HullProfile armorProfile;
    private final HullWear hullWear = new HullWear();
    private final VehicleFire fire = new VehicleFire(this);
    /** Def {@code fire_suppression}: automatic extinguisher charges. */
    public int fireSuppression;
    private final PlateWear plateWear = new PlateWear();
    public Vec3 centerOffset;
    public float curbWeight;
    /** Chassis mass added per kilogram of cargo; see StorageInfo#cargoMassPerKg. */
    public float cargoMassPerKg;
    /** Cargo kg past which the engine strains; 0 = none. StorageInfo#maxPayload. */
    public float maxPayload;
    private final VehicleFuelTank fuelTank = new VehicleFuelTank(this);
    private final VehicleFluids fluids = new VehicleFluids(this);
    @Nullable
    private VehicleCargoTank cargoTank;
    private final VehicleEnergyBuffer energyBuffer = new VehicleEnergyBuffer(this);
    /** Slotted battery item ({@link EnergyInfo#batterySlot}); drains into {@link #addEnergy}, never ejected on its own. */
    private ItemStack batteryItem = ItemStack.EMPTY;
    @Nullable
    private FuelSpec fuelSpec;
    private String cachedFuelId = "";
    private float cachedFuelEfficiency = 1f;
    /** What the hold weighs, recounted lazily. */
    private final CargoMass cargoMass = new CargoMass();
    /** Declared places other vehicles can be bolted to. Empty for everything that declares none. */
    public List<MountPointInfo> mountPoints = List.of();
    public List<MountZoneInfo> mountZones = List.of();
    /** Whether this vehicle can be bolted onto someone else's mount point. */
    public MountableInfo mountable = new MountableInfo();
    /** A mount read back from a save whose carrier has not been found yet. */
    @Nullable
    private VehicleMounts.Pending pendingMount;
    /** What this vehicle can pull and what can pull it. Empty for everything that declares none. */
    public TowInfo towing = TowInfo.NONE;
    @Nullable
    private ServiceBay service;
    public Map<String, ScreenInfo> screens = Map.of();
    /** {@code VehicleScreens.State}; untyped: absent on a dedicated server. */
    @Nullable
    public Object screenState;
    /** {@code VehicleRenderState}; untyped likewise. */
    @Nullable
    public Object renderState;
    @Nullable
    private CargoHold cargoHold;
    /** Saved hold of a def that no longer declares {@code cargo}: written back unread, never dropped. */
    @Nullable
    private ListTag cargoOrphan;
    private final VehicleParachute parachute = new VehicleParachute();
    /** Left a hold in flight: never seeks a deck below (the carrier's own ramp). */
    private boolean deckSeekBlocked;
    /** Blocks/tick downward on the last airborne tick; 0 grounded. */
    private double lastFall;
    /** Set while this vehicle is on the end of someone's hitch or cable. */
    @Nullable
    private volatile TowLink towLink;
    /** A coupling read back from a save whose tractor has not been found yet. */
    @Nullable
    private TowLinks.Pending pendingTow;
    public Vec3 deltaMovementO;
    private float xRot;
    public float xRotO;
    private float lerpXRot;
    private float yRot;
    public float yRotO;
    private float lerpYRot;
    private float zRot;
    public float zRotO;
    private float lerpZRot;
    private int lerpRotSteps;
    protected List<VehicleCubeOBB> vehicleCubeOBBs;
    protected VehicleCubeOBB mainCubeOBB;
    private List<OBB> cachedOBBs = List.of();
    private List<OBB> activeOBBs = List.of();
    private ChunkCollisionCache.Cursor collisionCursor;
    // Providers hand back real AABBs, cached and reused across ticks rather than rebuilt.
    // Hull swept against world, rewritten per substep; must not live on shared cube groups.
    private final VehicleBody body = new VehicleBody(new VehicleBody.Owner() {
        @Override
        public VehicleCubeOBB hullCube() {
            return mainCubeOBB;
        }

        @Override
        public float stepHeight() {
            return maxUpStep();
        }

        @Override
        public CarrierLink carrier() {
            return carrierLink;
        }

        @Override
        public PhysicsTrace trace() {
            return physicsTrace;
        }

        @Override
        public float spin() {
            return physicsEngine.angularVelocity.length();
        }

        @Override
        public void recordSweep(PhysicsTrace trace, PhysicsRig rig, int substep, int substeps, Vec3 requested) {
            trace.sweep(AbstractVehicle.this, rig, substep, substeps, requested);
        }
    });
    /** Damage to systems that are hull geometry rather than parts; see {@link #hullComponents()}. */
    @Nullable
    private HullComponents hullComponents;
    /** Engines flame out above this y. */
    public double flameoutY() {
        return Double.POSITIVE_INFINITY;
    }

    /** {@link VehicleSystems#engineWorks}: engine cells (empty: none) of {@link #engineCellPools}. */
    public final List<VehicleSystems.Cell> engineCells = new ArrayList<>();
    @Nullable
    public HullComponents engineCellPools;
    @Nullable
    private CompoundTag hullComponentSave;
    @Nullable
    private AABB preparedBounds;
    private boolean tickAnySolidNearby;
    private final Attitude.Cache rotation = new Attitude.Cache();
    /** Blocks; covers sample overshoot + block rounding. */
    private static final double SAMPLE_GATE_MARGIN = 2.0;
    /** Flattened body+part geometry, indexed once at startup; static after initData. */
    private List<VehicleCubeOBB> allCubeOBBs;
    @Nullable
    private VehicleHits hits;
    @Nullable
    private PartClipTracks clipTracks;
    @Nullable
    private ClipFrames clipFrames;
    private int[] cubeGroupIndex = new int[0];
    /** Group poses a solid cube or the main one: its transform is {@link #collisionBody()} geometry. */
    private boolean[] groupSolid = new boolean[0];
    /** Last {@link #refreshGroupTransforms} moved a {@link #groupSolid} group. */
    private boolean solidGroupsChanged;
    /** Owning part unit per entry of allCubeOBBs, or -1 for body cubes. */
    private int[] cubePartIndex = new int[0];
    private boolean[] cubeDetached = new boolean[0];
    /** Group forest, topological order; transforms must not live on shared cube groups. */
    private VehicleCubeGroup[] groupOrder = new VehicleCubeGroup[0];
    private int[] groupParent = new int[0];
    private Vector3f[] groupOffset = new Vector3f[0];
    private Quaternionf[] groupRotation = new Quaternionf[0];
    private double localMinX, localMinY, localMinZ, localMaxX, localMaxY, localMaxZ;
    private boolean localBoundsValid;
    private final Matrix3f scratchLocalRot = new Matrix3f();
    /**
     * mainCubeOBB excluded deliberately: hull's bounding volume, too large to stand on for
     * anything wing-shaped. Double-buffered: updateOBBs fills the unpublished one, then
     * publishes it via deckSnapshot.
     */
    private final DeckSnapshot[] deckSnapshotBuffers = {new DeckSnapshot(), new DeckSnapshot()};
    private int deckSnapshotSlot;
    private volatile DeckSnapshot deckSnapshot = DeckSnapshot.EMPTY;
    /** Count of allCubeOBBs declared as landing surface. */
    private int deckCubes;
    /** Pack-tagged `main` collider: outside {@link #allCubeOBBs}, so the deck set adds it. */
    private boolean mainOwnPiece;
    /**
     * This tick's frozen view of the carrier this vehicle is flying over, driving on or landing on.
     * Per vehicle and rewritten on the tick thread, so the solve reads numbers nobody else is touching.
     */
    private final CarrierLink carrierLink = new CarrierLink();
    /** Set while this vehicle's pose is derived from a carrier's rather than solved. */
    @Nullable
    private VehicleHarness harness;
    /** Consecutive ticks this vehicle has been parked on a deck, counting towards harness. */
    private int harnessDwell;
    /** Game time this vehicle last ticked, which says whether its old pose has been taken yet. */
    private long lastTickTime = Long.MIN_VALUE;
    /** Region whose thread last ticked this; -1 main thread. Written only under a region host. */
    private volatile int tickRegion = -1;
    /** The ride this vehicle takes from a deck it stands on while awake. */
    private final DeckCarry deckCarry = new DeckCarry();
    private int edgeQuarter;
    /** Vehicles asleep on this one. */
    private final List<AbstractVehicle> harnessedVehicles = new ArrayList<>(0);
    /** Whether this vehicle is currently in its level's carrier list. */
    private boolean carrierRegistered;
    /** Entities parented to this vehicle. */
    private final List<Entity> deckRiders = new ArrayList<>();
    /** Rider eye -> {@code entry} part frame, m. */
    public static final double ENTRY_REACH = 3.0;
    protected double structureLength;
    protected float bodyDepth;
    @OnlyIn(Dist.CLIENT)
    private VehicleAudio audio;
    public WarningReceiver warningReceiver;
    public PhysicsEngine physicsEngine;
    /** The working pose the rigid step runs against. */
    public final PhysicsRig physicsRig = new PhysicsRig();
    private final BodyState bodyState = new BodyState();
    /** Rig pose at the step's integration, before the travel sweep: flushed position. */
    private double stepStartX, stepStartY, stepStartZ;
    /** Client: driver-side prediction of this vehicle, null when not predicted. */
    @Nullable
    Prediction<ControlUnit> prediction;
    /** World view frozen for this vehicle's async solve. */
    private final ChunkCollisionCache.PinnedSections pinnedSections =
            new ChunkCollisionCache.PinnedSections();
    /** Physics trace recorder if one was requested; null otherwise. */
    @Nullable
    private PhysicsTrace physicsTrace;
    /** Consecutive ticks players have been shoving this hull back onto its wheels. */
    public int rightingHold;
    private final HashMap<LivingEntity, Vec3> dismountLocations;
    private final DetachedAnchors anchors = new DetachedAnchors(this, DETACHED_ANCHORS);
    protected boolean driverXYRotControl = false;
    /** Probe pick up -> spawn item carrying {@link com.wf.combinedassault.vehicle.item.VehicleSpawnItem#TAG_STATE}. */
    public boolean pickup = false;
    /** Def {@code breach_seconds}; null => server config. */
    @Nullable
    public Integer breachSeconds;
    /** Set each tick the autopilot wrote {@link #controlUnit}: no-driver reset skipped. */
    public boolean autopilotControl;
    private RemoteRole remoteRole = RemoteRole.MANNED;
    private final VehicleNetwork network = new VehicleNetwork(this);
    private List<LoadoutInfo> loadouts = List.of();
    /** Saved role state read before initData built the role. */
    @Nullable
    private CompoundTag remoteTag;
    /** {@link #board} -> {@link #onEnterVehicle}; -1 = default pick. */
    protected int requestedSeat = -1;
    /** Server: passenger id -> seat index, moved once every seat {@code hatch} involved is open. */
    private final Map<Integer, Integer> pendingSeats = new HashMap<>();
    private final DoorsBehind doorsBehind = new DoorsBehind(this);
    /** Claimed side (WarForge faction / team UUID), server only; null = crew's team. */
    @Nullable
    private UUID side;
    protected boolean canWade;
    @Nullable
    public float[] dryCabin;
    public boolean collision = true;
    public boolean remote = false;
    public PlayerTeam remoteTeam;
    public boolean protectPassenger;
    /** Data {@code entry}: the only ways aboard; empty => any side. */
    private List<SwitchableUnit<?>> entries = List.of();
    private List<Interaction> interactions = List.of();
    private Set<String> interactionClaims = Set.of();
    protected boolean dataInitialized;
    /** Shredded airframe stays this long: its hull draws until the client's cut is ready. */
    private static final int SHRED_TICKS = 10;
    /** Not {@link #destroyedTick}: a wreck sinks past its crush depth long after it was destroyed. */
    private int shreddedTick;
    protected int destroyedTick;
    protected int engineParticleTick;

    protected AbstractVehicle(EntityType<? extends AbstractVehicle> pEntityType, Level pLevel) {
        super(pEntityType, pLevel);
        this.vehicleId = EntityType.getKey(pEntityType);
        this.seats = new ArrayList<>();
        this.controlUnit = new ControlUnit();
        this.operatorChannel = new OperatorChannel(this);
        this.partUnits = new ArrayList<>();
        this.partUnitMap = Map.of();
        this.suspensionUnits = new ArrayList<>();
        this.decorationUnits = new HashMap<>();
        this.vehicleCubeOBBs = new ArrayList<>();
        this.curbWeight = 1000;
        this.viewInfo = new ViewInfo();
        this.energyInfo = new EnergyInfo();
        this.physicsEngine = new PhysicsEngine(this);
        this.dismountLocations = new HashMap<>();
        // A remotely operated vehicle reaches the client's entity list before its chunk is streamed,
        // so the HUD can draw it before it has ever ticked client-side.
        this.deltaMovementO = Vec3.ZERO;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(X_ROT, 0f);
        builder.define(Y_ROT, 0f);
        builder.define(Z_ROT, 0f);
        builder.define(ENERGY, 0f);
        builder.define(PART_MASS, 0f);
        builder.define(CARGO_MASS, 0f);
        builder.define(LINK, 1f);
        builder.define(LOADOUT, -1);
        builder.define(FUEL, "");
        builder.define(RADIO, "");
        builder.define(POWER, 0f);
        builder.define(ENGINE_SPEED, 0f);
        builder.define(ENGINE_ON, false);
        builder.define(DESTROYED, false);
        builder.define(KILL_POINT, new Vector3f(Float.NaN));
        builder.define(LIGHTS, (byte) 0);
        builder.define(IR_SIGHTS, 0);
        builder.define(SYSTEMS, new CompoundTag());
        builder.define(ARMOR_WEAR, new CompoundTag());
        builder.define(PLATE_WEAR, new CompoundTag());
        builder.define(DETACHED_ANCHORS, new CompoundTag());
        builder.define(CARGO_VIEW, new CompoundTag());
        builder.define(PARACHUTE_DEPLOYED, false);
        builder.define(HARNESS_CARRIER, -1);
        builder.define(DECK_CARRIER, -1);
        builder.define(DECK_LOCAL, new Vector3f());
        builder.define(DECK_LOCAL_ROTATION, new Quaternionf());
        builder.define(TOW_TRACTOR, -1);
        builder.define(TOW_HITCH, -1);
        builder.define(TOW_CABLE, 0f);
        builder.define(ROPE_HOLDER, -1);
        builder.define(ROPE_HITCH, -1);
        builder.define(HOSE, new CompoundTag());
        builder.define(HOSE_IN, -1);
        builder.define(BURN, 0f);
        builder.define(CARGO, new CompoundTag());
        builder.define(LOCK_MODE, (byte) 0);
        builder.define(LOCK_OWNER, Optional.empty());
        builder.define(LOCK_FACTION, Optional.empty());
    }

    @Override
    public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> dataValues) {
        super.onSyncedDataUpdated(dataValues);
        if (cargoTank != null && level().isClientSide() && dataValues.stream().anyMatch(value -> value.id() == CARGO.id())) {
            cargoTank.load(entityData.get(CARGO));
        }
        if (prediction != null) {
            prediction.resync(this);
        }
        if (dataValues.stream().anyMatch(value -> value.id() == ENERGY.id() || value.id() == PART_MASS.id()
                || value.id() == CARGO_MASS.id())) {
            refreshMass();
        }
        if (level().isClientSide() && hullComponents != null
                && dataValues.stream().anyMatch(value -> value.id() == SYSTEMS.id())) {
            hullComponents.fromSync(entityData.get(SYSTEMS));
        }
        if (level().isClientSide() && dataValues.stream().anyMatch(value -> value.id() == ARMOR_WEAR.id())) {
            hullWear.fromSync(entityData.get(ARMOR_WEAR));
        }
        if (level().isClientSide() && dataValues.stream().anyMatch(value -> value.id() == PLATE_WEAR.id())) {
            plateWear.fromSync(entityData.get(PLATE_WEAR));
        }
        if (dataValues.stream().anyMatch(value -> value.id() == X_ROT.id() || value.id() == Y_ROT.id() || value.id() == Z_ROT.id())) {
            float targetXRot = entityData.get(X_ROT);
            float targetYRot = entityData.get(Y_ROT);
            float targetZRot = entityData.get(Z_ROT);
            if (targetXRot != lerpXRot || targetYRot != lerpYRot || targetZRot != lerpZRot) {
                this.lerpRotSteps = reportSteps(1);
            }
            this.lerpXRot = targetXRot;
            this.lerpYRot = targetYRot;
            this.lerpZRot = targetZRot;
            if (firstTick) {
                this.xRotO = this.xRot = targetXRot;
                this.yRotO = this.yRot = targetYRot;
                this.zRotO = this.zRot = targetZRot;
            }
        }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putBoolean("Engine", isEngineOn());
        compound.putByte("Lights", entityData.get(LIGHTS));
        compound.putFloat("Energy", getEnergy());
        compound.putString("Fuel", fuelId());
        if (cargoTank != null) {
            compound.put("CargoTank", cargoTank.save());
        }
        if (!batteryItem.isEmpty()) {
            compound.put("BatteryItem", batteryItem.save(registryAccess()));
        }
        compound.putString("Radio", radioStation());
        compound.putFloat("Power", getPower());
        compound.putBoolean("Destroyed", isDestroyed());
        compound.putInt("DestroyedTick", destroyedTick);
        compound.putString(ICustomVehicle.TAG_VEHICLE_ID, this.getVehicleId().toString());
        compound.putString(ICustomVehicle.TAG_VEHICLE_DISPLAY_ID, this.getDisplayId().toString());
        compound.put("PartUnits", serializePartUnitsData());
        compound.put("DecorationUnits", serializeDecorationUnitsData());
        if (hullComponents != null) {
            hullComponents.save(compound);
        } else if (hullComponentSave != null) {
            // Saved again before anything asked for the systems, so hand back what came in rather
            // than building them just to write them out unchanged.
            compound.merge(hullComponentSave);
        }
        hullWear.save(compound);
        fire.save(compound);
        plateWear.save(compound);
        CompoundTag camoTag = camoLayer.save();
        if (!camoTag.isEmpty()) {
            compound.put("Camo", camoTag);
        }
        if (addonArmor.anyInstalled() || addonArmor.anySpentArrays()) {
            compound.put("AddonArmor", addonArmor.save());
        }
        VehicleMounts.save(this, compound);
        TowLinks.save(this, compound);
        if (crane != null) {
            compound.put("Crane", crane.save(registryAccess()));
        }
        ListTag hold = cargoHold != null ? cargoHold.save() : cargoOrphan;
        if (hold != null && !hold.isEmpty()) {
            compound.put(CargoHold.TAG, hold);
        }
        parachute.save(compound);
        CompoundTag remoteState = remoteRole.save();
        if (remoteState != null) {
            compound.put("Remote", remoteState);
        }
        compound.putInt("Loadout", loadoutIndex());
        if (side != null) {
            Nbt.putUUID(compound, "Side", side);
        }
        if (VehicleLock.of(this) != VehicleLock.OPEN) {
            compound.putByte("Lock", entityData.get(LOCK_MODE));
            entityData.get(LOCK_OWNER).ifPresent(id -> Nbt.putUUID(compound, "LockOwner", id));
            entityData.get(LOCK_FACTION).ifPresent(id -> Nbt.putUUID(compound, "LockFaction", id));
        }
        CompoundTag anchors = entityData.get(DETACHED_ANCHORS);
        if (!anchors.isEmpty()) {
            compound.put(DETACHED_ANCHORS_TAG, anchors.copy());
        }
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag compound) {
        // ContainerCraft reads the hold, and the list it reads into was sized before this vehicle knew
        // what it declared. Size it first, or a save holding a stack past the default size loses it.
        if (Nbt.contains(compound, ICustomVehicle.TAG_VEHICLE_ID, Tag.TAG_STRING)) {
            ResourceLocation savedVehicleId = Ids.tryParse(Nbt.getString(compound, ICustomVehicle.TAG_VEHICLE_ID));
            if (savedVehicleId != null) {
                CommonAssetsManager.vehicleDataManager().getVehicleData(savedVehicleId)
                        .ifPresent(data -> setContainerSize(data.getStorage().resolvedSlots()));
            }
        }
        super.readAdditionalSaveData(compound);
        // Held rather than applied: the systems are built from collision pieces, and on a load those
        // may not exist yet. Applied the first time anything asks what condition they are in.
        // Whole tag held => re-save merges stale Pos / Energy / items / parts over live state.
        hullComponentSave = HullComponents.stored(compound);
        hullComponents = null;
        hullWear.load(compound);
        fire.load(compound);
        plateWear.load(compound);
        if (Nbt.contains(compound, "Engine")) {
            // Raw: toggleEngine's system gate would build the pools before their pieces exist.
            entityData.set(ENGINE_ON, Nbt.getBoolean(compound, "Engine"));
        }
        entityData.set(LIGHTS, Nbt.getByte(compound, "Lights"));
        String radio = Nbt.getString(compound, "Radio");
        entityData.set(RADIO, RadioCarrier.validStation(radio) ? radio : "");
        if (Nbt.contains(compound, "Energy")) {
            setEnergy(Nbt.getFloat(compound, "Energy"));
        }
        // A save from before tanks knew what was in them arrives with no fluid at all; setEnergy
        // above has already given it the vehicle's own default, which is what it burned back then.
        if (Nbt.contains(compound, "Fuel", Tag.TAG_STRING)) {
            entityData.set(FUEL, Nbt.getString(compound, "Fuel"));
        }
        batteryItem = Nbt.contains(compound, "BatteryItem")
                ? ItemStack.parse(registryAccess(), Nbt.getCompound(compound, "BatteryItem")).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
        if (Nbt.contains(compound, "Power")) {
            setPower(Nbt.getFloat(compound, "Power"));
        }
        if (Nbt.contains(compound, "Loadout")) {
            setLoadout(Nbt.getInt(compound, "Loadout"));
        }
        if (Nbt.contains(compound, "Remote")) {
            if (remoteRole != RemoteRole.MANNED) {
                remoteRole.load(Nbt.getCompound(compound, "Remote"));
            } else {
                remoteTag = Nbt.getCompound(compound, "Remote");
            }
        }
        side = Nbt.hasUUID(compound, "Side") ? Nbt.getUUID(compound, "Side") : null;
        entityData.set(LOCK_MODE, Nbt.getByte(compound, "Lock"));
        entityData.set(LOCK_OWNER, Nbt.hasUUID(compound, "LockOwner") ? Optional.of(Nbt.getUUID(compound, "LockOwner"))
                : Optional.empty());
        entityData.set(LOCK_FACTION, Nbt.hasUUID(compound, "LockFaction") ? Optional.of(Nbt.getUUID(compound, "LockFaction"))
                : Optional.empty());
        if (Nbt.contains(compound, "Destroyed", Tag.TAG_ANY_NUMERIC)) {
            entityData.set(DESTROYED, Nbt.getBoolean(compound, "Destroyed"));
        }
        if (Nbt.contains(compound, "DestroyedTick", Tag.TAG_ANY_NUMERIC)) {
            destroyedTick = Nbt.getInt(compound, "DestroyedTick");
        }
        if (Nbt.contains(compound, ICustomVehicle.TAG_VEHICLE_ID, Tag.TAG_STRING)) {
            ResourceLocation vehicleId = Ids.tryParse(Nbt.getString(compound, ICustomVehicle.TAG_VEHICLE_ID));
            if (vehicleId != null) {
                this.vehicleId = VehicleRenames.resolve(vehicleId);
            }
        }
        if (Nbt.contains(compound, ICustomVehicle.TAG_VEHICLE_DISPLAY_ID, Tag.TAG_STRING)) {
            ResourceLocation displayId = Ids.tryParse(Nbt.getString(compound, ICustomVehicle.TAG_VEHICLE_DISPLAY_ID));
            if (displayId != null) {
                this.displayId = VehicleRenames.resolve(displayId);
            }
        }
        this.initData();
        if (cargoTank != null && Nbt.contains(compound, "CargoTank")) {
            cargoTank.load(Nbt.getCompound(compound, "CargoTank"));
        }
        if (Nbt.contains(compound, "PartUnits", Tag.TAG_COMPOUND)) {
            deserializePartUnitsData(Nbt.getCompound(compound, "PartUnits"));
        }
        if (Nbt.contains(compound, "DecorationUnits", Tag.TAG_COMPOUND)) {
            deserializeDecorationUnitsData(Nbt.getCompound(compound, "DecorationUnits"));
        }
        camoLayer.load(registryAccess(), Nbt.getCompound(compound, "Camo"));
        addonArmor.load(Nbt.getCompound(compound, "AddonArmor"));
        VehicleMounts.load(this, compound);
        TowLinks.load(this, compound);
        if (crane != null && Nbt.contains(compound, "Crane", Tag.TAG_COMPOUND)) {
            crane.load(Nbt.getCompound(compound, "Crane"), registryAccess());
        }
        ListTag hold = Nbt.getList(compound, CargoHold.TAG, Tag.TAG_COMPOUND);
        if (cargoHold != null) {
            cargoHold.load(hold);
        } else {
            cargoOrphan = hold.isEmpty() ? null : hold;
        }
        parachute.load(compound);
        if (Nbt.contains(compound, DETACHED_ANCHORS_TAG, Tag.TAG_COMPOUND)) {
            entityData.set(DETACHED_ANCHORS, Nbt.getCompound(compound, DETACHED_ANCHORS_TAG).copy());
        }
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeResourceLocation(this.getVehicleId());
        buffer.writeResourceLocation(this.getDisplayId());
        buffer.writeInt(destroyedTick);
        buffer.writeInt(edgeQuarter);
        buffer.writeNbt(serializePartUnitsData());
        buffer.writeNbt(serializeDecorationUnitsData());
        buffer.writeNbt(camoLayer.save());
        buffer.writeNbt(addonArmor.save());
        buffer.writeBoolean(crane != null);
        if (crane != null) {
            BoomCraneState.STREAM_CODEC.encode(buffer, crane.state());
        }
        buffer.writeInt(seats.size());
        for (Seat seat : seats) {
            buffer.writeInt(seat.passengerId);
        }
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        this.vehicleId = buffer.readResourceLocation();
        this.displayId = buffer.readResourceLocation();
        destroyedTick = buffer.readInt();
        edgeQuarter = buffer.readInt();
        initData();
        deserializePartUnitsData(buffer.readNbt());
        deserializeDecorationUnitsData(buffer.readNbt());
        camoLayer.load(registryAccess(), buffer.readNbt());
        addonArmor.load(buffer.readNbt());
        if (buffer.readBoolean()) {
            BoomCraneState state = BoomCraneState.STREAM_CODEC.decode(buffer);
            if (crane != null) {
                crane.accept(state);
            }
        }
        initDisplayData();
        int[] passengerIdsBySeat = new int[buffer.readInt()];
        for (int index = 0; index < passengerIdsBySeat.length; index += 1) {
            passengerIdsBySeat[index] = buffer.readInt();
        }
        setSeats(passengerIdsBySeat);
    }

    public void writeData(CompoundTag data) {
        data.putString(ICustomVehicle.TAG_VEHICLE_ID, getVehicleId().toString());
        Entity driver = getDriver();
        if (driver != null) {
            data.putInt("driverId", driver.getId());
            PlayerTeam team = driver.getTeam();
            if (team != null) {
                data.putString("teamName", team.getName());
            }
        }
        data.putBoolean("Destroyed", isDestroyed());
    }

    public void readData(CompoundTag data) {
        if (Nbt.contains(data, "driverId")) {
            operatorChannel.setId(Nbt.getInt(data, "driverId"));
        }
        if (Nbt.contains(data, "teamName")) {
            remoteTeam = level().getScoreboard().getPlayerTeam(Nbt.getString(data, "teamName"));
        } else {
            remoteTeam = null;
        }
        if (Nbt.contains(data, "Destroyed")) {
            entityData.set(DESTROYED, Nbt.getBoolean(data, "Destroyed"));
        }
    }

    public void remoteTick() {}

    private CompoundTag serializePartUnitsData() {
        CompoundTag partUnitsTag = new CompoundTag();
        partUnits.forEach((partUnit -> {
            CompoundTag partTag = partUnit.serializeNBT(registryAccess());
            if (partTag.isEmpty()) {
                return;
            }
            partUnitsTag.put(partUnit.getId(), partTag);
        }));
        return partUnitsTag;
    }

    private void deserializePartUnitsData(CompoundTag partUnitsTag) {
        if (partUnitsTag != null) {
            partUnits.forEach(partUnit -> {
                if (Nbt.contains(partUnitsTag, partUnit.getId(), Tag.TAG_COMPOUND)) {
                    CompoundTag partTag = Nbt.getCompound(partUnitsTag, partUnit.getId());
                    partUnit.deserializeNBT(registryAccess(), partTag);
                }
            });
        }
    }

    private CompoundTag serializeDecorationUnitsData() {
        CompoundTag decorationUnitsTag = new CompoundTag();
        decorationUnits.values().forEach((decorationUnit -> {
            CompoundTag partTag = decorationUnit.serializeNBT(registryAccess());
            if (partTag.isEmpty()) {
                return;
            }
            decorationUnitsTag.put(decorationUnit.getId(), partTag);
        }));
        return decorationUnitsTag;
    }

    private void deserializeDecorationUnitsData(CompoundTag decorationUnitsTag) {
        if (decorationUnitsTag == null) {
            return;
        }
        for (String id : Nbt.keys(decorationUnitsTag)) {
            if (Nbt.contains(decorationUnitsTag, id, Tag.TAG_COMPOUND)) {
                CompoundTag partTag = Nbt.getCompound(decorationUnitsTag, id);
                DecorationUnit decorationUnit = DecorationUnit.of(id, this, partTag);
                decorationUnit.deserializeNBT(registryAccess(), partTag);
                decorationUnits.put(id, decorationUnit);
            }
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide()) {
            if (!dataInitialized) {
                initData();
            }
            remoteRole.added();
            if (!loadouts.isEmpty() && loadoutIndex() < 0) {
                Loadouts.select(this, 0, null);
            }
        } else {
            VehicleShards.added(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide()) {
            remoteRole.removed();
        } else {
            VehicleShards.removed(this);
        }
        CarrierDecks.unregister(this);
        carrierRegistered = false;
        OversizedVehicles.setRegistered(this, false);
        oversizedRegistered = false;
        RemovalReason reason = getRemovalReason();
        if (!level().isClientSide() && reason == RemovalReason.KILLED && cargoHold != null) {
            cargoHold.releaseAll();
        }
        // reason null = tracking ends, chunk's save follows: removal reason not yet set when an unloading chunk stops tracking.
        boolean unloaded = reason == null || reason == RemovalReason.UNLOADED_TO_CHUNK || reason == RemovalReason.UNLOADED_WITH_PLAYER;
        if (level() instanceof ServerLevel server) {
            network.removed(server, unloaded);
        }
        if (!level().isClientSide() && unloaded) {
            // Own links were saved with this entity; the far ends wait for it to load again.
            VehicleParenting.unloadAll(this);
            VehicleHarness.unloadAll(this);
            VehicleHarness.unload(this);
            TowLinks.unload(this);
            if (crane != null) {
                crane.hook().unload();
            }
        } else {
            VehicleParenting.releaseAll(this, true);
            VehicleHarness.releaseAll(this, true);
            VehicleHarness.detach(this, true);
            TowLinks.detach(this);
            if (crane != null && !level().isClientSide()) {
                crane.drop();
            }
        }
        partUnits.forEach((PartUnit::onRemoved));
        if (!level().isClientSide()) {
            for (Entity operator : new ArrayList<>(getDetachedOperators())) {
                operator.stopRiding();
            }
        }
    }

    public void initDisplayData() {
        ClientAssetsManager.INSTANCE.getVehicleDisplay(this.getDisplayId()).ifPresent(this::initDisplayData);
    }

    public void initData() {
        CommonAssetsManager.vehicleDataManager()
                .getVehicleData(this.getVehicleId())
                .ifPresentOrElse(this::initData,
                    () -> {
                        CombinedAssault.LOGGER.error("No vehicle data found for {}", vehicleId);
                        this.discard();
                    }
                );
    }

    public void initDisplayData(VehicleDisplay<?, ?> display) {
        VehicleModel vehicleModel = display.getVehicleModel();
        if (vehicleModel != null) {
            VehicleRenderState.of(this).hull = vehicleModel.createInstance();
        }
        if (display.getCabinDisplay() != null) {
            VehicleModel cabinModel = display.getCabinDisplay().getVehicleModel();
            if (cabinModel != null) {
                VehicleRenderState.of(this).cabin = cabinModel.createInstance();
            }
        }
    }

    private boolean ladders;

    public boolean hasLadders() {
        return ladders;
    }

    private void initData(BaseVehicleData<?> vehicleData) {
        ladders = vehicleData.hasLadders();
        if (getHealth() < 0) {
            setMaxHealth(vehicleData.getMaxHealth());
            setHealth(vehicleData.getMaxHealth());
        }
        this.name = vehicleData.getName();
        this.viewInfo = vehicleData.getViewInfo();
        setEnergyInfo(vehicleData.getEnergyInfo());
        // curbWeight = declared mass; everything carried adds to it. Must land before first
        // refuel/mass read (ctor default is a throwaway 1).
        this.curbWeight = vehicleData.getPhysicsInfo().mass;
        this.cargoMassPerKg = vehicleData.getStorage().cargoMassPerKg;
        this.maxPayload = vehicleData.getStorage().maxPayload;
        this.mountPoints = vehicleData.getMountPoints();
        this.mountZones = vehicleData.getMountZones();
        this.mountable = vehicleData.getMountable();
        this.towing = vehicleData.getTowing();
        this.service = vehicleData.getService() == null ? null : new ServiceBay(vehicleData.getService());
        this.screens = vehicleData.getScreens();
        if (vehicleData.getCargo().enabled()) {
            CargoHold hold = new CargoHold(this, vehicleData.getCargo());
            if (cargoHold != null) {
                hold.load(cargoHold.save());
            } else if (cargoOrphan != null) {
                hold.load(cargoOrphan);
                cargoOrphan = null;
            }
            cargoHold = hold;
        } else if (cargoHold != null) {
            cargoOrphan = cargoHold.save();
            cargoHold = null;
        }
        setContainerSize(vehicleData.getStorage().resolvedSlots());
        this.physicsEngine.mass = vehicleData.getPhysicsInfo().mass;
        this.physicsEngine.center = vehicleData.getPhysicsCenter();
        this.physicsEngine.canDestroyBlock = vehicleData.getPhysicsInfo().canDestroyBlock;
        this.physicsEngine.radarCrossSection = vehicleData.getPhysicsInfo().radarCrossSection;
        float friction = vehicleData.getPhysicsInfo().friction;
        this.physicsEngine.friction = Float.isNaN(friction) ? defaultFriction(physicsEngine.mass) : friction;
        this.physicsEngine.destroyExplosionVelocity = vehicleData.getPhysicsInfo().destroyExplosionVelocity;
        this.physicsEngine.density = vehicleData.getPhysicsInfo().density;
        this.physicsEngine.liquidDamping = vehicleData.getPhysicsInfo().liquidDamping;
        this.defenseStats = vehicleData.getDefenseStats();
        this.armorProfile = vehicleData.getArmor();
        this.addonArmor.bind(vehicleData.getAddonMounts());
        this.centerOffset = vehicleData.getCenterOffset();
        this.cargoFills = vehicleData.getModel().mounts().of(NodeRole.CARGO_FILL);
        VehicleStructOBBs vehicleStruct = vehicleData.getVehicleStructObbs();
        // Reruns on every load (/data merge, save path): appending kept a stale part set first in partUnits.
        int[] riders = seats.stream().mapToInt(seat -> seat.passengerId).toArray();
        this.vehicleCubeOBBs.clear();
        this.partUnits.forEach(PartUnit::onRemoved);
        List<PartUnit<?>> replaced = List.copyOf(this.partUnits);
        this.partUnits.clear();
        this.seats.clear();
        this.vehicleCubeOBBs.addAll(vehicleStruct.obbs());
        this.mainCubeOBB = vehicleStruct.mainCubeOBB();
        if (mainCubeOBB != null) {
            this.towing = vehicleData.towing(mainCubeOBB);
        }
        this.structureLength = vehicleData.getStructureLength();
        this.bodyDepth = vehicleData.getBodyDepth();
        BaseVehicleData.PartUnitsAndSeats partUnitsAndSeats = vehicleData.createPartUnits(this);
        VehicleRebuild.Result rebuilt = VehicleRebuild.continued(partUnitsAndSeats, replaced, riders,
                vehicleData.getEntry(), getVehicleId());
        this.partUnits.addAll(rebuilt.parts());
        this.suspensionUnits.clear();
        this.suspensionUnits.addAll(rebuilt.suspensions());
        this.seats.addAll(rebuilt.seats());
        this.pickup = vehicleData.canPickUp();
        this.breachSeconds = vehicleData.breachSeconds();
        this.fireSuppression = vehicleData.fireSuppression();
        this.loadouts = vehicleData.getLoadouts();
        this.canWade = vehicleData.canWade();
        this.dryCabin = vehicleData.dryCabin();
        if (vehicleData.withWarningReceiver()) {
            this.warningReceiver = new WarningReceiver(this);
        }
        this.protectPassenger = vehicleData.isProtectPassenger();
        Map<String, PartUnit<?>> map = rebuilt.byId();
        this.partUnitMap = map;
        this.entries = rebuilt.entries();
        this.interactions = vehicleData.getInteractions();
        this.interactionClaims = vehicleData.getInteractionClaims();
        ClipRig clipRig = vehicleData.getClipRig();
        this.clipTracks = clipRig == null ? null
                : PartClipTracks.bind(clipRig, map, String.valueOf(vehicleData.getVehicleId()), String.valueOf(getDisplayId()));
        this.clipFrames = ClipFrames.bind(clipTracks, vehicleData.getModel().rig().frames(), vehicleData.getFrameGroups(),
                partUnitsAndSeats.groups(), map);
        HitModel hitModel = vehicleData.getHitModel();
        this.hits = hitModel == null ? null
                : new VehicleHits(this, hitModel, partUnitsAndSeats.groups(), map, clipTracks, clipFrames);
        BoomCraneData craneData = vehicleData.getCrane();
        this.crane = craneData == null ? null : new BoomCrane(this, craneData, crane);
        vehicleData.injectInto(this);
        network.configure(vehicleData.networkNode());
        if (vehicleData.remote() == null) {
            this.remoteRole = RemoteRole.MANNED;
        } else if (this.remoteRole == RemoteRole.MANNED) {
            this.remoteRole = RemoteRoles.create(this, vehicleData.remote());
            if (remoteTag != null) {
                this.remoteRole.load(remoteTag);
                remoteTag = null;
            }
        }
        // Re-index from scratch; initData runs more than once, on the save and spawn data paths,
        // and parts finish attaching cubes here.
        this.allCubeOBBs = null;
        this.body.pieces().clear();
        this.hullComponents = null;
        SuspensionUnit.calibrateRestLengths(this);
        updateOBBs();
        this.dataInitialized = true;
        poseStill = 0;
    }

    @NotNull
    @Override
    public ResourceLocation getVehicleId() {
        return this.vehicleId;
    }

    @Override
    public void setVehicleId(@NotNull ResourceLocation vehicleId) {
        this.vehicleId = vehicleId;
    }

    @Override
    public ResourceLocation getDisplayId() {
        if (this.displayId == null) {
            return this.vehicleId;
        }
        return this.displayId;
    }

    @Override
    public void setDisplayId(ResourceLocation displayId) {
        this.displayId = displayId;
        if (!level().isClientSide()) {
            PacketDistributor.sendToPlayersTrackingEntity(this, new ServerVehicleChangeDisplay(this.getId(), displayId));
        }
    }

    /** Fitted kit's hardpoint {@code vehicle_name} > def name; type name until the def is applied. */
    @Override
    protected Component getTypeName() {
        for (PartUnit<?> part : partUnits) {
            if (part instanceof WeaponUnit unit && unit.kit() != null) {
                String named = unit.hardpoint().vehicleName(unit.kit());
                if (named != null) {
                    return Component.translatable(named);
                }
            }
        }
        return name == null ? super.getTypeName() : name;
    }

    @Override
    public void tick() {
        if (collision && shredded()) {
            collision = false;
        }
        PhysicsTrace trace = physicsTrace;
        if (trace != null) {
            trace.beginTick(this);
        }
        lastTickTime = TickClock.now(level());
        if (!level().isClientSide() && operatorChannel.consume(controlUnit)) {
            controlUnit.face(edgeQuarter);
            if (predictable()) {
                Prediction.due(this);
            }
        }
        if (remoteRole.linkLost()) {
            controlUnit.neutral();
        }
        VehicleParenting.capture(this);
        long baseAt = TrialProfile.start();
        super.tick();
        deltaMovementO = getDeltaMovement();
        tickPosAndRot();
        TrialProfile.stop(TrialProfile.Stage.BASE, baseAt);
        long upkeepAt = TrialProfile.start();
        if (!level().isClientSide() && !this.isRemoved()) {
            clearVacantIrSights();
            fire.tick((ServerLevel) level());
            if (hullComponents != null && hullComponents.dirty()) {
                entityData.set(SYSTEMS, hullComponents.toSync());
            }
            if (hullWear.dirty()) {
                entityData.set(ARMOR_WEAR, hullWear.toSync());
            }
            if (plateWear.dirty()) {
                entityData.set(PLATE_WEAR, plateWear.toSync());
            }
            if (isEngineOn() && !VehicleSystems.engineWorks(this)) {
                toggleEngine(false);
            }
            remoteRole.tick();
            network.tick((ServerLevel) level());
            VehicleResupply.tick(this);
            FuelHose.tick(this);
            TowRope.tick(this);
            if (crane != null) {
                crane.tick((ServerLevel) level());
            }
            syncCargo();
            VehicleBattery.tick(this);
            float partMass = addonArmor.mass();
            for (PartUnit<?> part : partUnits) {
                partMass += part.mass();
            }
            boolean partsChanged = partMass != entityData.get(PART_MASS);
            if (partsChanged) {
                entityData.set(PART_MASS, partMass);
            }
            if (cargoMass.tick(this) | partsChanged) {
                refreshMass();
            }
            VehicleMounts.tickPending(this);
            TowLinks.tickPending(this);
            RegionHost regions = PhysicsStep.regionHost();
            if (regions != null) {
                int region = regions.currentRegion();
                tickRegion = region;
                TowSolver.tickOwn(this, region);
            }
            if (cargoHold != null) {
                cargoHold.tick();
            }
            parachute.tick(this);
            tickLanding();
            if (tickCount == 1 && !keepsRiders()) {
                boolean keptOperator = false;
                for (Entity passenger : new ArrayList<>(getPassengers())) {
                    // A remotely connected operator has an anchor recorded the moment they connect; anyone
                    // else came attached to a vehicle that had not ticked yet, which is how a restored or
                    // item-spawned one arrives, and is stale. Ejecting the operator too dismounted them
                    // beside the drone instead of returning them to their body.
                    if (getDetachedBodyAnchor(passenger) == null) {
                        passenger.stopRiding();
                    } else {
                        keptOperator = true;
                    }
                }
                if (!keptOperator) {
                    clearDetachedBodyAnchors();
                }
            }
            if (isDestroyed()) {
                // Towed wreck stays; at least 30 s left once let go.
                destroyedTick = towLink == null ? destroyedTick + 1 : Math.min(destroyedTick + 1, wreckTicks() - 20 * 30);
                if (shredded() ? ++shreddedTick > SHRED_TICKS : destroyedTick > wreckTicks()) {
                    this.discard();
                }
            }
            if (camoLayer.isDirty()) {
                camoLayer.markClean();
                PacketDistributor.sendToPlayersTrackingEntity(this, new ServerCamoSync(getId(), camoLayer.save()));
            }
            if (addonArmor.isDirty()) {
                addonArmor.markClean();
                PacketDistributor.sendToPlayersTrackingEntity(this, new ServerAddonArmorSync(getId(), addonArmor.save()));
            }
        }
        TrialProfile.stop(TrialProfile.Stage.UPKEEP, upkeepAt);
        boolean stepped = false;
        boolean railed = isRailed();
        boolean pinned = railed || pinned();
        boolean harnessed = VehicleHarness.isHarnessed(this) || pinned;
        boolean mounted = VehicleHarness.isMounted(this) || pinned;
        // A mount waiting for its carrier holds still rather than falling off where the carrier will be.
        boolean resting = !level().isClientSide() && (pendingMount != null || skipRestingSolve());
        if (level().isClientSide()) {
            if (prediction != null && !prediction.tick(this)) {
                dropPrediction();
            }
            if (prediction == null && !this.isRemoved() && !harnessed && !outranServer()) {
                aiStep();
            }
            tickSound();
            tickParticle();
            if (warningReceiver != null) {
                warningReceiver.tick();
            }
            if (isDestroyed()) {
                destroyedTick += 1;
            }
        } else if (!this.isRemoved() && (!harnessed || mounted)) {
            // An emplacement still burns fuel and builds power, because a mounted weapon has to be
            // able to spin up its traverse. What a harness skips is the solve, not the housekeeping;
            // a merely parked vehicle skips both, but it also wakes the moment its engine starts.
            tickEnergy();
            tickFuelLeak();
            tickPower();
            tickEngineSpeed();
            // Housekeeping above still runs while resting; only the solve is worth skipping.
            if (!resting && !harnessed && mainCubeOBB != null) {
                prepareStep();
                PhysicsStep.register(this);
                stepped = true;
            }
        }
        if (!stepped) {
            finishTick(trace, false);
        }
        if (crane != null && level().isClientSide()) {
            crane.clientTick();
        }
    }

    @Nullable
    private BoomCrane crane;

    @Nullable
    public BoomCrane crane() {
        return crane;
    }

    /** A railway sets the pose: no solve, on either side. */
    public boolean isRailed() {
        return false;
    }

    /** Held in place from outside: no solve, housekeeping runs, saved as usual. */
    protected boolean pinned() {
        return false;
    }

    private double stillX, stillY, stillZ;
    private float stillXRot, stillYRot, stillZRot;
    private int poseStill;

    /**
     * Consecutive unsolved server ticks at an identical pose, capped at 2. A solved tick resets it:
     * the heartbeat re-samples terrain under a parked hull.
     */
    private void trackPose(boolean solved) {
        if (level().isClientSide()) {
            return;
        }
        if (!solved && getX() == stillX && getY() == stillY && getZ() == stillZ
                && xRot == stillXRot && yRot == stillYRot && zRot == stillZRot) {
            if (poseStill < 2) {
                poseStill++;
            }
            return;
        }
        poseStill = 0;
        stillX = getX();
        stillY = getY();
        stillZ = getZ();
        stillXRot = xRot;
        stillYRot = yRot;
        stillZRot = zRot;
    }

    /** Server: pose unchanged for two unsolved ticks; a suspension sample of it is current. */
    public boolean poseSettled() {
        return poseStill >= 2;
    }

    private void finishTick(@Nullable PhysicsTrace trace, boolean solved) {
        long rightAt = TrialProfile.start();
        if (!level().isClientSide() && DroneNetBlock.catchable(this) && DroneNetBlock.caught(level(), this)) {
            if (DroneNetBlock.caught(level(), getBoundingBox().move(xo - getX(), yo - getY(), zo - getZ()))) {
                setPos(xo, yo, zo);
            }
            setDeltaMovement(Vec3.ZERO);
        }
        if (!level().isClientSide()) {
            VehicleRighting.tick(this);
            TrialProfile.stop(TrialProfile.Stage.PARTS, rightAt);
            // Before the OBBs and this vehicle's own riders are resolved, so everything aboard moves
            // with the deck in the same tick it does.
            long carryAt = TrialProfile.start();
            deckCarry.tick(this);
            TrialProfile.stop(TrialProfile.Stage.HARNESS, carryAt);
            rightAt = TrialProfile.start();
        }
        trackPose(solved);
        afterVehicleRot();
        tickParts();
        if (clipTracks != null) {
            clipTracks.tick();
            if (clipFrames != null) {
                clipFrames.refresh();
            }
            if (hits != null) {
                hits.refreshClips();
            }
        }
        if (!pendingSeats.isEmpty()) {
            tickPendingSeats();
        }
        doorsBehind.tick();
        tickDecorations();
        TrialProfile.stop(TrialProfile.Stage.PARTS, rightAt);
        this.level().getProfiler().push("vehicle_obb");
        long obbAt = TrialProfile.start();
        updateOBBs();
        holdBlockedMounts();
        TrialProfile.stop(TrialProfile.Stage.OBB, obbAt);
        this.level().getProfiler().pop();
        this.level().getProfiler().push("vehicle_riders");
        long ridersAt = TrialProfile.start();
        VehicleParenting.tick(this);
        TrialProfile.stop(TrialProfile.Stage.RIDERS, ridersAt);
        long harnessAt = TrialProfile.start();
        VehicleHarness.applyChildren(this, true);
        this.level().getProfiler().pop();
        VehicleHarness.tick(this);
        TrialProfile.stop(TrialProfile.Stage.HARNESS, harnessAt);
        if (trace != null) {
            trace.endTick(this);
        }
    }

    private void postMoveEvent() {
        VehicleMoveEvent __event = new VehicleMoveEvent(this);
        NeoForge.EVENT_BUS.post(__event);
        if (__event.isCanceled()) {
            this.setDeltaMovement(Vec3.ZERO);
        }
    }

    protected void tickEnergy() {
        float energy = getEnergy();
        energy = Math.max(0, energy - burnPerTick() * getPower() / 100);
        setEnergy(energy);
        if (energy <= 0) {
            // A dry tank forgets what was in it, which is the only way to change fuels without
            // draining one by hand.
            setFuelFluid(Fluids.EMPTY);
        }
    }

    /** Tank empty from a pool at 0 health in this many ticks; leak = capacity x x^2 / this, x = depth below PRISTINE. */
    private static final float LEAK_TICKS = 40 * 20;

    private void tickFuelLeak() {
        if (level().isClientSide() || isElectric() || !EnergySystem.active() || EnergyConfig.get().infiniteFuel()) {
            return;
        }
        float energy = rawEnergy();
        HullComponents pools = hullComponents();
        if (energy <= 0 || pools.isEmpty()) {
            return;
        }
        float ratio = 1;
        for (int i = 0; i < pools.size(); i++) {
            if (pools.kind(i) == ComponentKind.FUEL && pools.maxHealth(i) > 0) {
                ratio = Math.min(ratio, pools.health(i) / pools.maxHealth(i));
            }
        }
        float x = 1 - ratio / ComponentState.PRISTINE.minRatio;
        if (x <= 0) {
            return;
        }
        energy = Math.max(0, energy - energyInfo.capacityUnits() * x * x / LEAK_TICKS);
        setEnergy(energy);
        if (energy <= 0) {
            setFuelFluid(Fluids.EMPTY);
        }
    }

    protected void tickPower() {
        FluidState fluidState = level().getFluidState(BlockPos.containing(new Vec3(mainCubeOBB.obb().center())));
        if (!canWade && !fluidState.isEmpty()) {
            setPower(0);
            return;
        }
        if (getEnergy() == 0) {
            setPower(0);
            return;
        }
        if (isDestroyed()) {
            setPower(Math.max(getPower() - 10, 0));
            return;
        }
        setPower(Mth.clamp(getPower() + (isEngineOn() ? 1 : -1), 0, 100));
    }

    protected void tickEngineSpeed() {
        float engineSpeed = getEngineSpeed();
        if (hasPower() && engineSpeed <= 60) {
            setEngineSpeed(Math.max(engineSpeed + (isEngineOn() ? 1 : -1), 0));
        }
    }









    /** Ticks of stillness before a grounded or floating vehicle drops to the reduced solve rate. */
    private static final int REST_TICKS_TO_SLEEP = 20;

    /**
     * Ticks between full solves while resting; a heartbeat, not a stop. A missed wake costs
     * latency, not a vehicle stuck hanging.
     */
    private static final int REST_SOLVE_INTERVAL = 10;

    private static final double REST_LINEAR = 0.003;
    private static final float REST_ANGULAR = 0.002f;

    private int physicsRestTicks;

    /** A resting hull re-derives the same contacts and zero movement every tick; redundant. */
    protected boolean skipRestingSolve() {
        if (!atRest()) {
            physicsRestTicks = 0;
            return false;
        }
        if (physicsRestTicks < REST_TICKS_TO_SLEEP) {
            physicsRestTicks++;
            return false;
        }
        return level().isClientSide() || !heartbeat();
    }

    /**
     * Train-wide phase (head's age; entity id / game time: trace differs per run): own phases => each heartbeat woke
     * the coupled bodies for 20 ticks, theirs woke it back, parked train never slept.
     */
    private boolean heartbeat() {
        return TowLinks.head(this).tickCount % REST_SOLVE_INTERVAL == 0;
    }

    /** Solve skipped but for the heartbeat. */
    public boolean resting() {
        return physicsRestTicks >= REST_TICKS_TO_SLEEP;
    }

    /** Restarts the stillness count: a state change the velocity thresholds do not see. */
    public void holdAwake() {
        physicsRestTicks = 0;
    }

    /** Keys and sticks the drive code reads; subclasses add persistent command state. */
    protected boolean controlsNeutral() {
        ControlUnit input = controlUnit;
        return !(input.forward || input.backward || input.left || input.right || input.up || input.down
                || input.leftYaw || input.rightYaw);
    }

    /** Afloat counts: no waves => damped heave settles under REST_LINEAR. */
    protected boolean restSupported() {
        return onGround() || physicsEngine.afloat();
    }

    private boolean atRest() {
        if (mainCubeOBB == null || !restSupported() || this.isRemoved()) {
            return false;
        }
        if (carrierLink.active() || TowLinks.awake(this) || !controlsNeutral()) {
            return false;
        }
        Vec3 movement = getDeltaMovement();
        return movement.lengthSqr() <= REST_LINEAR * REST_LINEAR
                && physicsEngine.angularVelocity.lengthSquared() <= REST_ANGULAR * REST_ANGULAR;
    }





    /** Tick thread; never during the step (island tasks run while the tick thread waits). */
    public void queueRecoil(WeaponUnit weaponUnit, float recoil) {
        physicsEngine.recoil(weaponUnit, recoil);
    }


    /**
     * The snapshot cursor this tick's contacts were resolved through, or null before the first
     * tick that found anything nearby.
     */
    @Nullable
    public ChunkCollisionCache.Cursor collisionCursor() {
        return collisionCursor;
    }

    /** Whether the outer box fully contains the inner one. False when nothing was prepared. */
    private static boolean covers(@Nullable AABB outer, AABB inner) {
        return outer != null
                && outer.minX <= inner.minX && outer.minY <= inner.minY && outer.minZ <= inner.minZ
                && outer.maxX >= inner.maxX && outer.maxY >= inner.maxY && outer.maxZ >= inner.maxZ;
    }

    private List<CollisionProvider.Session> openProviderSessions(AABB hullBounds) {
        List<CollisionProvider> registered = CollisionProviders.PROVIDERS.values();
        if (registered.isEmpty()) {
            return List.of();
        }
        List<CollisionProvider.Session> sessions = new ArrayList<>(registered.size());
        for (int i = 0, size = registered.size(); i < size; i++) {
            CollisionProvider.Session session = registered.get(i).begin(this, hullBounds);
            if (session != null) {
                sessions.add(session);
            }
        }
        return sessions;
    }

    @Override
    public void move(@NotNull MoverType pType, Vec3 pPos) {
        this.setPos(this.getX() + pPos.x, this.getY() + pPos.y, this.getZ() + pPos.z);
    }

    @Override
    public boolean isInvulnerableTo(@NotNull DamageSource source) {
        return super.isInvulnerableTo(source)
                || (!VehicleConfig.common().allowMeleeDamageVehicle() && source.is(DamageTypes.PLAYER_ATTACK));
    }

    @Override
    public boolean hurt(@NotNull DamageSource damageSource, float amount) {
        if (HitRouter.foreign(level(), this)) {
            HitRouter.defer(level(), this, () -> hurt(damageSource, amount));
            return true;
        }
        // A second kill in the same tick would discard it before the client hears of the first.
        if (shredded()) {
            return false;
        }
        VehicleAttackEvent __VehicleAttackEvent = new VehicleAttackEvent(this, damageSource, amount);
        NeoForge.EVENT_BUS.post(__VehicleAttackEvent);
        if (__VehicleAttackEvent.isCanceled()) {
            return false;
        }
        if (this.isInvulnerableTo(damageSource)) {
            return false;
        } else {
            if (!level().isClientSide()) {
                // Being shot is the clearest possible sign that a parked vehicle's situation has
                // changed. Wake it before the damage lands, so knockback and a wreck's collapse
                // are solved rather than held in place by the harness.
                VehicleHarness.wake(this);
                this.level().broadcastDamageEvent(this, damageSource);
                DamageSystem.hurt(damageSource, amount, this);
                ProbeJobs.cancelOn(this, ProbeJobs.Reason.TARGET_HURT);
                // Wreck: health is its own pool again (setDestroyed); alive: every system failed.
                boolean ammunition = hullComponents().takeAmmoStruck() && VehicleExplosion.shellsAboard(this);
                if (isDestroyed() ? this.getHealth() <= 0 : ammunition || allSystemsLost()) {
                    if (isDestroyed()) {
                        this.discard();
                    } else {
                        Spall.onDestroyed(this);
                        this.getPassengers().forEach(Entity::stopRiding);
                        setDestroyed();
                        if (!implodes()) {
                            VehicleExplosion.detonate(this, damageSource.getEntity(), ammunition);
                        }
                        if (!shredsWhenDestroyed()) {
                            VehiclePartSpawner.spawnDestroyedParts(this, ammunition);
                        }
                    }
                }
            }
            this.markHurt();
            return true;
        }
    }

    /** Alive vehicle is destroyed by damage once this holds. */
    protected boolean allSystemsLost() {
        return VehicleSystems.allFailed(this);
    }

    public SoundEvent getHurtSound(@NotNull DamageSource pDamageSource) {
        return VehicleSoundEvents.VEHICLE_HURT.get();
    }

    /** Engine audio state, 0..1 ({@link EngineSound.Input}); SPEED over 100 m/s unless a type knows its maximum. */
    public float audioInput(EngineSound.Input input) {
        return switch (input) {
            case POWER -> getPower() / 100;
            case RPM -> hasPower() ? getEngineSpeed() / 100 : 0;
            case THROTTLE -> 0;
            case SPEED -> (float) (getDeltaMovement().length() * 20 / 100);
        };
    }

    @OnlyIn(Dist.CLIENT)
    protected void tickSound() {
        if (audio == null) {
            audio = new VehicleAudio(this);
        }
        audio.tick();
        if (isDestroyed() && tickCount % 20 == 0) {
            Level level = this.level();
            level.playLocalSound(
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    SoundEvents.FIRE_AMBIENT,
                    SoundSource.BLOCKS,
                    0.6F + level.random.nextFloat() * 0.4F,
                    0.8F + level.random.nextFloat() * 0.4F,
                    false
            );
        }
    }

    @OnlyIn(Dist.CLIENT)
    protected void tickParticle() {
        Level level = level();
        if (!level.isClientSide()) {
            return;
        }
        if (mainCubeOBB != null && tickCount % 5 == 0 && getDeltaMovement().length() > 0.01f) {
            ParticleUtil.spawnWaterSurfaceBubbles(level, random, mainCubeOBB);
        }
        if (isDestroyed() && !VehicleShards.hides(this)) {
            // Not into the fireball.
            if (destroyedTick >= 15 && destroyedTick < 20 * 30 && destroyedTick % 5 == 0) {
                ParticleUtil.spawnDestroyedVehicleCloud(level,
                        new Vec3(mainCubeOBB.obb().center()),
                        (float) Math.max(mainCubeOBB.width, mainCubeOBB.depth),
                        mainCubeOBB.height);
            }
            if (tickCount % 20 == 0) {
                ParticleUtil.spawnWreckageSmoke(level, getBoundingBox(), 5);
            }
            if (destroyedTick < ParticleUtil.AMMUNITION_FIRE) {
                for (PartUnit<?> part : partUnits) {
                    if (part.isDetached() && ComponentDamage.kind(part) == ComponentKind.TURRET) {
                        ParticleUtil.spawnAmmunitionFire(level, part.worldPivotPosition(),
                                new Vec3(rotYXZ().transform(new Vector3f(0, 1, 0))), destroyedTick);
                    }
                }
            }
        }
    }

    protected abstract Vec3 tickMove();

    /** Pack {@code friction} absent, N. */
    protected float defaultFriction(float mass) {
        return 2000f;
    }

    /** Hitched or on a cable (not slung): lateral grip is the step's towed-axle row. */
    public boolean towedOnWheels() {
        TowLink link = towLink();
        return link != null && link.mode() != TowMode.SLING;
    }

    /** Unsprung gear down: contact rows frictionless, pack {@code friction} = rolling resistance. */
    public boolean rollsOnGear() {
        return false;
    }

    /** Shifts its weight against the drive: no squat, no dive. */
    public boolean balances() {
        return false;
    }

    /** Struts do work of their own: a climb is not paid out of speed. */
    public boolean legsLift() {
        return false;
    }

    /** Weight held by the controller ({@link #tickMove}); the step applies no gravity. */
    public boolean weightCarried() {
        return false;
    }

    /** Client: attitude predicted locally, synced rotation ignored. */
    protected boolean clientOwnsAttitude() {
        return false;
    }

    protected void tickPosAndRot() {
        this.xRotO = this.xRot;
        this.yRotO = this.yRot;
        this.zRotO = this.zRot;
        if (!level().isClientSide()) {
            VehicleHarness.follow(this);
        }
        if (level().isClientSide()) {
            if (VehicleHarness.clientFollow(this)) {
                return;
            }
            // Awake on a deck: the pose belongs in the carrier's rendered frame, not the world's.
            if (deckCarry.clientFollow(this)) {
                return;
            }
            if (prediction != null) {
                return;
            }
            if (this.lerpSteps > 0 && distanceToSqr(lerpX, lerpY, lerpZ) > FAR_MOVE * FAR_MOVE) {
                setPos(lerpX, lerpY, lerpZ);
                setXRot(lerpXRot);
                setYRot(lerpYRot);
                setZRot(lerpZRot);
                setOldPosAndRot();
                zRotO = zRot;
                lerpSteps = 0;
                lerpRotSteps = 0;
            }
            if (this.lerpSteps > 0) {
                double dX = this.getX() + (this.lerpX - this.getX()) / (double)this.lerpSteps;
                double dY = this.getY() + (this.lerpY - this.getY()) / (double)this.lerpSteps;
                double dZ = this.getZ() + (this.lerpZ - this.getZ()) / (double)this.lerpSteps;
                this.lerpSteps -= 1;
                this.setPos(dX, dY, dZ);
            }
            if (this.lerpRotSteps > 0 && !clientOwnsAttitude()) {
                float dXRot = Mth.wrapDegrees(lerpXRot - this.getXRot());
                float dYRot = Mth.wrapDegrees(lerpYRot - this.getYRot());
                float dZRot = Mth.wrapDegrees(lerpZRot - this.getZRot());
                if (Math.abs(dYRot) > 90 && Math.abs(dZRot) > 90) {
                    this.xRot = Mth.wrapDegrees(180 - this.xRot);
                    this.xRotO = Mth.wrapDegrees(180 - this.xRotO);
                    this.yRot += Math.signum(dYRot) * 180;
                    this.yRotO += Math.signum(dYRot) * 180;
                    this.zRot += Math.signum(dZRot) * 180;
                    this.zRotO += Math.signum(dZRot) * 180;
                    dXRot = Mth.wrapDegrees(lerpXRot - this.getXRot());
                    dYRot = Mth.wrapDegrees(lerpYRot - this.getYRot());
                    dZRot = Mth.wrapDegrees(lerpZRot - this.getZRot());
                }
                this.setXRot(this.getXRot() + dXRot / this.lerpRotSteps);
                this.setYRot(this.getYRot() + dYRot / this.lerpRotSteps);
                this.setZRot(this.getZRot() + dZRot / this.lerpRotSteps);
                this.lerpRotSteps -= 1;
            }
        }
    }

    protected void tickParts() {
        partUnits.forEach(PartUnit::tick);
        if (service != null) {
            service.tick(this);
        }
    }

    protected void tickDecorations() {
        decorationUnits.values().forEach(PartUnit::tick);
    }

    protected void afterVehicleRot() {
        float dXRot = xRot - xRotO;
        float dYRot = yRot - yRotO;
        float dZRot = zRot - zRotO;
        partUnits.forEach(partUnit -> partUnit.afterVehicleRot(dXRot, dYRot, dZRot));
        if (level().isClientSide()) {
            Player player = LocalVehiclePlayer.instance().getPlayer();
            if (player.getVehicle() == this && (!driverXYRotControl || player != getDriver())) {
                boolean rotTp = viewInfo.passengerViewRot.rotByVehicleInThirdPerson && LocalVehiclePlayer.instance().viewType == LocalVehiclePlayer.ViewType.THIRD_PERSON;
                boolean rotOp = viewInfo.passengerViewRot.rotByVehicleInOperator && LocalVehiclePlayer.instance().viewType == LocalVehiclePlayer.ViewType.OPERATOR;
                if (rotTp || rotOp) {
                    if (rotOp) {
                        player.xRotO = player.xRotO + dXRot;
                        player.setXRot(player.getXRot() + dXRot);
                    }
                    PartUnit<?> seat = getOwnOperatorUnit(player);
                    float dYaw = dYRot + (rotOp && seat != null ? seat.rideYawStep() : 0);
                    player.yRotO = player.yRotO + dYaw;
                    player.setYRot(player.getYRot() + dYaw);
                    player.setYBodyRot(player.yBodyRot + dYaw);
                }
            }
        } else {
            getPassengers().stream()
                    .filter(passenger -> !(passenger instanceof Player))
                    .forEach(passenger -> {
                        passenger.yRotO = passenger.yRotO + dYRot;
                        passenger.setYRot(passenger.getYRot() + dYRot);
                    });
        }
    }


    @Override
    public List<OBB> getOBBs() {
        return activeOBBs;
    }

    /** Every collider piece, body then parts, posed as of {@link #updateOBBs}; the OBB list's order. */
    public List<VehicleCubeOBB> colliderPieces() {
        updateOBBs();
        return allCubeOBBs == null ? List.of() : allCubeOBBs;
    }

    @Nullable
    @Override
    public Vec3 clip(Vec3 from, Vec3 to) {
        return VectorUtil.closestHitObbPosition(this, from, to);
    }

    @Nullable
    @Override
    public Entity illuminatedTarget(Entity missile) {
        return GuidedRounds.illuminated(missile);
    }

    @Nullable
    @Override
    public Beam guidanceBeam(Entity missile) {
        return GuidedRounds.beam(missile);
    }

    /** {@code VehicleRender} draws hull/hit debug itself. */
    @Override
    public boolean drawsDebugOBBs() {
        return false;
    }

    /**
     * Keeps {@link #activeOBBs} in step with which parts are detached. A detached part rides its
     * own entity, so leaving it in the collision list would go on colliding, inflate the AABB and
     * offer a landing surface. Only rebuilds when the detach state actually changed, and shares
     * the cached list outright while nothing is detached.
     */
    /** @return a cube's detached flag changed */
    private boolean refreshActiveOBBs() {
        boolean changed = false;
        boolean anyDetached = false;
        for (int i = 0; i < cubeDetached.length; i++) {
            int part = cubePartIndex[i];
            boolean detached = part >= 0 && partUnits.get(part).isDetached()
                    || allCubeOBBs.get(i) != mainCubeOBB && pieceShed(allCubeOBBs.get(i));
            anyDetached |= detached;
            if (cubeDetached[i] != detached) {
                cubeDetached[i] = detached;
                changed = true;
            }
        }
        if (!changed) {
            return false;
        }
        if (!anyDetached) {
            activeOBBs = cachedOBBs;
            return true;
        }
        List<OBB> obbs = new ArrayList<>(cachedOBBs.size());
        for (int i = 0; i < cubeDetached.length; i++) {
            if (!cubeDetached[i]) {
                obbs.add(cachedOBBs.get(i));
            }
        }
        activeOBBs = Collections.unmodifiableList(obbs);
        return true;
    }

    /**
     * This vehicle's frame and walkable geometry as of its last bounding box update. Never null,
     * and a vehicle with nothing walkable reads as empty. Take it once per operation, do not hold
     * it, since it is replaced rather than mutated.
     */
    public DeckSnapshot deckSnapshot() {
        return deckSnapshot;
    }

    public SoundType deckSoundType() {
        return SoundType.METAL;
    }

    public List<Entity> deckRiders() {
        return deckRiders;
    }

    @Override
    public boolean collides() {
        return collision;
    }

    @Override
    @Nullable
    public DeckCarrier carriedBy() {
        HarnessCarrier harness = VehicleHarness.carrierOf(this);
        return harness != null ? harness : carrierLink.carrier();
    }

    @Override
    public void updateOBBs() {
        if (mainCubeOBB == null) {
            return;
        }
        boolean rebuilt = allCubeOBBs == null;
        if (rebuilt) {
            buildOBBIndex();
        }
        boolean detachChanged = refreshActiveOBBs();
        boolean groupsChanged = refreshGroupTransforms();
        if (groupsChanged && hits != null) {
            hits.poseLegs();
        }
        if (rebuilt || detachChanged || groupsChanged || hits != null && !hits.boundsCurrent()) {
            localVersion++;
        }
        // Wheel travel moves non-solid cubes only: every tick driven, 47 pieces (mim104) re-tested for nothing.
        collisionStale |= rebuilt || detachChanged || solidGroupsChanged;
        if (detachChanged) {
            physicsRestTicks = 0;
        }
        if (posedSettled && posedAt()) {
            return;
        }

        Quaternionf vehicleRotation = rotYXZShared();
        int structureCubes = allCubeOBBs.size();
        DeckSnapshot deck = deckSnapshotBuffers[deckSnapshotSlot];
        if (deckSlotVersion[deckSnapshotSlot] == localVersion) {
            for (int i = 0; i <= structureCubes; i++) {
                VehicleCubeOBB cubeOBB = i == structureCubes ? mainCubeOBB : allCubeOBBs.get(i);
                int group = cubeGroupIndex[i];
                cubeOBB.update(this, vehicleRotation, groupOffset[group], groupRotation[group]);
            }
            publishOBBs(deck, vehicleRotation, deckBoxCount, deckLandingCount);
            notePosed();
            return;
        }
        deckSlotVersion[deckSnapshotSlot] = localVersion;
        float[] deckBoxes = deck.boxBuffer(structureCubes + 1);
        float[] landingBoxes = deckCubes > 0 ? deck.deckBoxBuffer(deckCubes) : deck.deckBoxes();
        deck.shapeBuffers(structureCubes + 1);
        float[] frames = deck.frames();
        ConvexHull[] shapes = deck.hulls();
        boolean[] landing = deck.landing();
        int landingCount = 0;
        int boxCount = 0;
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0, size = structureCubes; i <= size; i++) {
            VehicleCubeOBB cubeOBB = i == size ? mainCubeOBB : allCubeOBBs.get(i);
            int group = cubeGroupIndex[i];
            cubeOBB.update(this, vehicleRotation, groupOffset[group], groupRotation[group]);

            // A detached part rides its own entity now. Keep posing it so nothing reads a stale
            // pose, but leave it out of the hull's bounds and deck surfaces.
            if (i < size && cubeDetached[i]) {
                continue;
            }

            Vector3f center = cubeOBB.localCenter();
            Vector3f extents = cubeOBB.obb().extents();
            cubeOBB.localRotation().get(scratchLocalRot);
            float rx = Math.abs(scratchLocalRot.m00) * extents.x + Math.abs(scratchLocalRot.m10) * extents.y + Math.abs(scratchLocalRot.m20) * extents.z;
            float ry = Math.abs(scratchLocalRot.m01) * extents.x + Math.abs(scratchLocalRot.m11) * extents.y + Math.abs(scratchLocalRot.m21) * extents.z;
            float rz = Math.abs(scratchLocalRot.m02) * extents.x + Math.abs(scratchLocalRot.m12) * extents.y + Math.abs(scratchLocalRot.m22) * extents.z;
            // A piece declared not solid is still shot at and still bounds the hull, but nothing
            // stands on it and nothing collides with it: a mudguard, an aerial, a mirror.
            if ((i < size || mainOwnPiece) && cubeOBB.isSolid()) {
                int o = boxCount * 6;
                deckBoxes[o] = center.x - rx;
                deckBoxes[o + 1] = center.y - ry;
                deckBoxes[o + 2] = center.z - rz;
                deckBoxes[o + 3] = center.x + rx;
                deckBoxes[o + 4] = center.y + ry;
                deckBoxes[o + 5] = center.z + rz;
                int f = boxCount * DeckSnapshot.FRAME;
                Quaternionf local = cubeOBB.localRotation();
                frames[f] = center.x;
                frames[f + 1] = center.y;
                frames[f + 2] = center.z;
                frames[f + 3] = extents.x;
                frames[f + 4] = extents.y;
                frames[f + 5] = extents.z;
                frames[f + 6] = local.x;
                frames[f + 7] = local.y;
                frames[f + 8] = local.z;
                frames[f + 9] = local.w;
                shapes[boxCount] = cubeOBB.hull();
                landing[boxCount] = cubeOBB.isDeck();
                if (cubeOBB.isDeck() && landingCount < deckCubes) {
                    System.arraycopy(deckBoxes, o, landingBoxes, landingCount * 6, 6);
                    landingCount++;
                }
                boxCount++;
            }
            if (center.x - rx < minX) minX = center.x - rx;
            if (center.y - ry < minY) minY = center.y - ry;
            if (center.z - rz < minZ) minZ = center.z - rz;
            if (center.x + rx > maxX) maxX = center.x + rx;
            if (center.y + ry > maxY) maxY = center.y + ry;
            if (center.z + rz > maxZ) maxZ = center.z + rz;
        }
        if (hits != null) {
            double[] bounds = {minX, minY, minZ, maxX, maxY, maxZ};
            hits.extendBounds(bounds);
            minX = bounds[0]; minY = bounds[1]; minZ = bounds[2];
            maxX = bounds[3]; maxY = bounds[4]; maxZ = bounds[5];
        }
        localMinX = minX; localMinY = minY; localMinZ = minZ;
        localMaxX = maxX; localMaxY = maxY; localMaxZ = maxZ;
        localBoundsValid = minX <= maxX;
        // Off the poses just written, and before any solve reads them. Relative geometry only
        // changes when a bone moves, which is once a tick, here.
        if (collisionStale) {
            body.pieces().refresh(mainCubeOBB, allCubeOBBs, cubeDetached);
            collisionStale = false;
        }
        deckBoxCount = boxCount;
        deckLandingCount = landingCount;
        publishOBBs(deck, vehicleRotation, boxCount, landingCount);
        notePosed();
    }

    /**
     * Pose + {@link #localVersion} the cubes and deck were last posed at. Skip needs two consecutive
     * reposes at it: {@code positionO} must have caught up with {@code position}.
     */
    private double posedX, posedY, posedZ;
    private float posedXRot, posedYRot, posedZRot;
    private int posedVersion = -1;
    private boolean posedSettled;

    private boolean posedAt() {
        return localVersion == posedVersion && getX() == posedX && getY() == posedY && getZ() == posedZ
                && xRot == posedXRot && yRot == posedYRot && zRot == posedZRot;
    }

    private void notePosed() {
        posedSettled = posedAt();
        posedX = getX();
        posedY = getY();
        posedZ = getZ();
        posedXRot = xRot;
        posedYRot = yRot;
        posedZRot = zRot;
        posedVersion = localVersion;
    }

    private void publishOBBs(DeckSnapshot deck, Quaternionf vehicleRotation, int boxCount, int landingCount) {
        setBoundingBox(makeBoundingBox());

        deck.set(vehicleRotation, getYRot(),
                getX() + centerOffset.x, getY() + centerOffset.y, getZ() + centerOffset.z,
                boxCount, landingCount);
        deckSnapshot = deck;
        deckSnapshotSlot ^= 1;
        boolean isCarrier = landingCount > 0;
        if (isCarrier != carrierRegistered) {
            CarrierDecks.setRegistered(this, isCarrier);
            carrierRegistered = isCarrier;
        }
        boolean oversized = OversizedVehicles.qualifies(this);
        if (oversized != oversizedRegistered) {
            OversizedVehicles.setRegistered(this, oversized);
            oversizedRegistered = oversized;
        }
    }

    private boolean oversizedRegistered;
    /**
     * Bumped when local geometry (cube index, detached flags, group transforms, hit bounds) changes; a deck slot
     * written at the current version holds current local boxes => {@link #updateOBBs} poses only.
     */
    private int localVersion;
    private boolean collisionStale;
    private final int[] deckSlotVersion = {-1, -1};
    private int deckBoxCount, deckLandingCount;

    private void translateOBBs(double dx, double dy, double dz) {
        if (mainCubeOBB == null) {
            return;
        }
        if (allCubeOBBs == null) {
            updateOBBs();
            return;
        }
        posedSettled = false;
        float fx = (float) dx;
        float fy = (float) dy;
        float fz = (float) dz;
        for (int i = 0, size = allCubeOBBs.size(); i <= size; i++) {
            VehicleCubeOBB cubeOBB = i == size ? mainCubeOBB : allCubeOBBs.get(i);
            cubeOBB.translate(fx, fy, fz, dx, dy, dz);
        }
    }

    private void buildOBBIndex() {
        List<VehicleCubeOBB> cubes = new ArrayList<>(vehicleCubeOBBs);
        for (PartUnit<?> partUnit : partUnits) {
            cubes.addAll(partUnit.getPartCubeOBBs());
        }
        allCubeOBBs = List.copyOf(cubes);
        cubePartIndex = new int[cubes.size()];
        cubeDetached = new boolean[cubes.size()];
        Arrays.fill(cubePartIndex, -1);
        int cubeCursor = vehicleCubeOBBs.size();
        for (int p = 0, parts = partUnits.size(); p < parts; p++) {
            for (int c = partUnits.get(p).getPartCubeOBBs().size(); c > 0; c--) {
                cubePartIndex[cubeCursor++] = p;
            }
        }
        int declaredDeck = 0;
        for (int i = 0, size = cubes.size(); i < size; i++) {
            if (cubes.get(i).isDeck()) {
                declaredDeck++;
            }
        }
        mainOwnPiece = !cubes.contains(mainCubeOBB);
        deckCubes = declaredDeck + (mainOwnPiece && mainCubeOBB.isDeck() ? 1 : 0);

        List<OBB> obbs = new ArrayList<>(cubes.size());
        for (VehicleCubeOBB cubeOBB : cubes) {
            obbs.add(cubeOBB.obb());
        }
        cachedOBBs = Collections.unmodifiableList(obbs);
        activeOBBs = cachedOBBs;

        List<VehicleCubeGroup> order = new ArrayList<>();
        Map<VehicleCubeGroup, Integer> indexOf = new IdentityHashMap<>();
        order.add(null);
        for (int i = 0, size = cubes.size(); i <= size; i++) {
            VehicleCubeOBB cubeOBB = i == size ? mainCubeOBB : cubes.get(i);
            indexGroupChain(cubeOBB.group, order, indexOf);
        }
        if (hits != null) {
            for (VehicleCubeGroup group : hits.groups()) {
                indexGroupChain(group, order, indexOf);
            }
        }

        groupOrder = order.toArray(new VehicleCubeGroup[0]);
        groupParent = new int[groupOrder.length];
        groupOffset = new Vector3f[groupOrder.length];
        groupRotation = new Quaternionf[groupOrder.length];
        for (int i = 0; i < groupOrder.length; i++) {
            VehicleCubeGroup group = groupOrder[i];
            groupParent[i] = group == null || group.parent == null ? -1 : indexOf.get(group.parent);
            groupOffset[i] = new Vector3f();
            groupRotation[i] = new Quaternionf();
        }

        cubeGroupIndex = new int[cubes.size() + 1];
        for (int i = 0, size = cubes.size(); i <= size; i++) {
            VehicleCubeOBB cubeOBB = i == size ? mainCubeOBB : cubes.get(i);
            cubeGroupIndex[i] = cubeOBB.group == null ? 0 : indexOf.get(cubeOBB.group);
        }
        groupSolid = new boolean[groupOrder.length];
        for (int i = 0, size = cubes.size(); i <= size; i++) {
            groupSolid[cubeGroupIndex[i]] |= i == size || cubes.get(i).isSolid();
        }
        if (hits != null) {
            hits.index(indexOf);
        }
    }

    private static void indexGroupChain(VehicleCubeGroup group, List<VehicleCubeGroup> order, Map<VehicleCubeGroup, Integer> indexOf) {
        if (group == null || indexOf.containsKey(group)) {
            return;
        }
        indexGroupChain(group.parent, order, indexOf);
        indexOf.put(group, order.size());
        order.add(group);
    }

    /** @return a group's offset or rotation changed (NaN => changed). */
    private boolean refreshGroupTransforms() {
        boolean changed = false;
        solidGroupsChanged = false;
        for (int i = 0; i < groupOrder.length; i++) {
            VehicleCubeGroup group = groupOrder[i];
            if (group == null) {
                continue;
            }
            Vector3f offset = groupOffset[i];
            Quaternionf rotation = groupRotation[i];
            float ox = offset.x, oy = offset.y, oz = offset.z, rx = rotation.x, ry = rotation.y, rz = rotation.z, rw = rotation.w;
            offset.set((float) (group.pivot.x + group.offset.x), (float) (group.pivot.y + group.offset.y),
                    (float) (group.pivot.z + group.offset.z));
            int parent = groupParent[i];
            if (parent < 0) {
                rotation.set(group.rotation);
            } else {
                groupRotation[parent].transform(offset);
                offset.add(groupOffset[parent]);
                groupRotation[parent].mul(group.rotation, rotation);
            }
            boolean moved = !(ox == offset.x && oy == offset.y && oz == offset.z && rx == rotation.x && ry == rotation.y
                    && rz == rotation.z && rw == rotation.w);
            changed |= moved;
            solidGroupsChanged |= moved && groupSolid[i];
        }
        return changed;
    }

    @Override
    protected AABB makeBoundingBox() {
        if (remote || !dataInitialized || !localBoundsValid) {
            return AABB.ofSize(position(), 1, 1, 1);
        }
        Quaternionf rotation = rotYXZShared();
        Vector3f corner = new Vector3f();
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 8; i++) {
            corner.set(
                    (float) ((i & 1) == 0 ? localMinX : localMaxX),
                    (float) ((i & 2) == 0 ? localMinY : localMaxY),
                    (float) ((i & 4) == 0 ? localMinZ : localMaxZ));
            rotation.transform(corner);
            if (corner.x < minX) minX = corner.x;
            if (corner.y < minY) minY = corner.y;
            if (corner.z < minZ) minZ = corner.z;
            if (corner.x > maxX) maxX = corner.x;
            if (corner.y > maxY) maxY = corner.y;
            if (corner.z > maxZ) maxZ = corner.z;
        }
        double originX = getX() + centerOffset.x;
        double originY = getY() + centerOffset.y;
        double originZ = getZ() + centerOffset.z;
        return new AABB(
                minX + originX, minY + originY, minZ + originZ,
                maxX + originX, maxY + originY, maxZ + originZ);
    }

    @Override
    protected void addPassenger(Entity pPassenger) {
        if (pPassenger instanceof LivingEntity livingEntity) {
            onEnterVehicle(livingEntity);
            super.addPassenger(pPassenger);
        }
    }

    @Override
    protected void removePassenger(Entity pPassenger) {
        if (pPassenger instanceof LivingEntity livingEntity) {
            Vec3 dismountLocation = null;
            PartUnit<?> partUnit = getOwnOperatorUnit(livingEntity);
            if (partUnit != null) {
                dismountLocation = partUnit.worldDismountPosition();
            }
            if (dismountLocation == null) {
                DoorUnit doorUnit = getNearestDoorUnit(livingEntity);
                if (doorUnit != null) {
                    dismountLocation = doorUnit.worldDismountPosition();
                    if (dismountLocation == null) {
                        dismountLocation = doorUnit.worldPosition(doorUnit.getPivotOffset()).subtract(0, pPassenger.getEyeHeight() / 2, 0);
                    }
                }
            }
            if (dismountLocation == null) {
                dismountLocation = relativeRotPos(position().add(mainCubeOBB.obb().extents().x + 1, 1, partUnit != null ? partUnit.getSeatOffset().z : 0), false);
            }
            dismountLocations.put(livingEntity, dismountLocation);
            super.removePassenger(pPassenger);
            onLeaveVehicle(livingEntity);
        }
    }

    @Override
    @Nullable
    public Telemetry datalink() {
        return remoteRole.telemetry();
    }

    public List<LoadoutInfo> loadouts() {
        return loadouts;
    }

    public int loadoutIndex() {
        return entityData.get(LOADOUT);
    }

    @Nullable
    public LoadoutInfo loadout() {
        int index = loadoutIndex();
        return index >= 0 && index < loadouts.size() ? loadouts.get(index) : null;
    }

    /** Raw state; {@link Loadouts#select} moves hardware. */
    public void setLoadout(int index) {
        entityData.set(LOADOUT, index);
    }

    public float link() {
        return entityData.get(LINK);
    }

    public VehicleNetwork network() {
        return network;
    }

    public RemoteRole remote() {
        return remoteRole;
    }

    /** The operator's own direct-attitude mode in effect, either side; null => none. */
    @Nullable
    public DirectAttitude directAttitude() {
        return null;
    }

    /** Movement capability for autonomy; override per class. */
    public Mobility mobility() {
        return Mobility.NONE;
    }

    /** Boarding opens in the chase view, not the seat's. */
    public boolean boardsInThirdPerson() {
        return false;
    }

    /** First look pitch in a seat without a weapon, degrees; {@link #crewReclined}: from the hull. */
    public float seatedPitch(float current) {
        return current;
    }

    /** Strapped in on their backs: heads turn with the hull, no push blacks them out. */
    public boolean crewReclined() {
        return false;
    }

    public void setRemote(RemoteRole role) {
        this.remoteRole = role;
    }

    /** Remote operator out of reach: inputs are dropped. */
    public boolean linkLost() {
        return remoteRole.linkLost();
    }

    /** Operated from a parked body, never boarded. */
    public boolean isRemote() {
        return remoteRole.operated();
    }

    @Override
    public double laserMassKg() {
        return physicsEngine.mass;
    }

    @Override
    public double laserArmorMm(Vec3 beamDirection) {
        return armorProfile == null ? 0
                : armorProfile.nominal(HullFace.of(rotYXZ(), beamDirection.scale(-1).toVector3f()));
    }

    @Override
    public double laserResistance() {
        return defenseStats.laserResistance;
    }

    @Override
    public boolean interceptEngageable() {
        return remoteRole.engageable();
    }

    @Override
    public ContactClass interceptClass() {
        return remoteRole.interceptClass();
    }

    @Override
    @Nullable
    public UUID interceptControlId() {
        return null;
    }

    @Override
    @Nullable
    public UUID interceptTeamId() {
        return remoteRole.side();
    }

    @Override
    public void blast(ExplosionAEF explosion, BlastPayload payload, Vec3 centre) {
        if (HitRouter.foreign(level(), this)) {
            HitRouter.defer(level(), this, () -> blast(explosion, payload, centre));
            return;
        }
        VehicleBlastResolver.resolve(this, explosion.compat, explosion, payload, centre);
    }

    /** Rigid body: a blast never set a vehicle's {@code deltaMovement}. */
    @Override
    public boolean pushedByBlast() {
        return false;
    }

    /** As a blast at the hull: positioned, no armour-penetration answer. */
    @Override
    public void interceptDamage(float amount) {
        hurt(VehicleDamageTypes.Sources.explosion(registryAccess(), null, null, position()), amount);
    }

    @Override
    public void interceptKill() {
        if (!isDestroyed()) {
            interceptDamage(getMaxHealth() + defenseStats.damageThreshold);
        }
        if (!isDestroyed() && !isRemoved()) {
            getPassengers().forEach(Entity::stopRiding);
            setDestroyed();
        }
    }

    /** Seat's {@code hatch} open; no hatch => true. */
    public boolean hatchOpen(Seat seat) {
        SwitchableUnit<?> hatch = seat.partUnit.hatch();
        return hatch == null || opened(hatch);
    }

    /** On and its clip run out; no clip => on suffices. */
    public boolean opened(SwitchableUnit<?> part) {
        if (!part.isOn()) {
            return false;
        }
        PartClipTracks.Track track = clipTracks == null ? null : clipTracks.track(part.getId());
        return track == null || track.progress(1) >= 1;
    }

    public List<SwitchableUnit<?>> entries() {
        return entries;
    }

    public List<Interaction> interactions() {
        return interactions;
    }

    /** Part {@code id}'s generated door node replaced by an interaction. */
    public boolean interactionClaims(String id) {
        return interactionClaims.contains(id);
    }

    /** Seats {@code entry} leads to: its {@code entry_via} seats, those it is the {@code hatch} of + their turn-in partners; it is none's => every seat. */
    public boolean serves(SwitchableUnit<?> entry, Seat seat) {
        if (seat.partUnit.entryVia() == entry) {
            return true;
        }
        boolean hatch = false;
        for (Seat other : seats) {
            if (other.partUnit.hatch() == entry) {
                hatch = true;
                if (other == seat || seat.partUnit.turnOut() == other.partUnit) {
                    return true;
                }
            }
        }
        return !hatch;
    }

    /** {@code entry} open and {@code entity}'s eye within {@link #ENTRY_REACH} m of it. */
    public boolean reaches(SwitchableUnit<?> entry, Entity entity) {
        return !entry.isDetached() && opened(entry)
                && entry.worldPosition(entry.getPivotOffset()).distanceTo(entity.getEyePosition()) <= ENTRY_REACH;
    }

    /** {@code seat}'s {@code blocked_by_zone} holds a mount. */
    public boolean zoneBlocks(Seat seat) {
        String zone = seat.partUnit.getData().getBlockedByZone();
        if (zone == null) {
            return false;
        }
        String prefix = zone + "#";
        for (AbstractVehicle mounted : harnessedVehicles) {
            String id = VehicleHarness.mountIdOf(mounted);
            if (id != null && id.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** No door shuts {@code seat} off: one of its {@code doors} open, wrecked or gone, or it has none. Vehicles without {@code entry}. */
    public boolean doorOpen(Seat seat) {
        List<SwitchableUnit<?>> doors = seat.partUnit.doors();
        if (!entries.isEmpty() || doors.isEmpty()) {
            return true;
        }
        for (SwitchableUnit<?> door : doors) {
            if (door.isDetached() || door.isDestroyed() || opened(door)) {
                return true;
            }
        }
        return false;
    }

    /** {@code entity} stands in the hull, deck below and roof above, and sees {@code seat}. */
    private boolean aboard(Entity entity, Seat seat) {
        if (hits == null) {
            return false;
        }
        Vec3 eye = entity.getEyePosition();
        Vec3 at = seat.partUnit.worldPosition(seat.partUnit.getSeatOffset());
        return at.distanceToSqr(eye) <= 36 && hits.surface(eye, eye.add(0, 4, 0)) != null && hits.surface(eye, eye.subtract(0, 2.5, 0)) != null
                && hits.probeReaches(eye, at, VehicleHits.NONE, 0);
    }

    /** {@code doors} seat <-> open seat of a vehicle without {@code entry}: the shut-off one, or null. */
    @Nullable
    private Seat crossed(@Nullable Seat from, Seat to) {
        if (from == null || !entries.isEmpty() || from.partUnit.doors().isEmpty() == to.partUnit.doors().isEmpty()) {
            return null;
        }
        return from.partUnit.doors().isEmpty() ? to : from;
    }

    /** No {@code entry}: {@link #doorOpen} or standing inside; else one leading to {@code seat} {@link #reaches} {@code entity}. */
    public boolean mayBoard(Entity entity, Seat seat) {
        if (zoneBlocks(seat) || !VehicleLock.permits(this, entity)) {
            return false;
        }
        if (entries.isEmpty()) {
            return doorOpen(seat) || aboard(entity, seat);
        }
        for (SwitchableUnit<?> entry : entries) {
            if (serves(entry, seat) && reaches(entry, entity)) {
                return true;
            }
        }
        return false;
    }

    /** Riders loaded with this vehicle stay aboard. */
    protected boolean keepsRiders() {
        return false;
    }

    /** Metres a rail car has rolled toward its front. */
    public double rolled(float partialTick) {
        return 0;
    }

    /** Rail car on track with an overhead wire. */
    public boolean underWire() {
        return false;
    }

    /** Position of a rail car's lever; NaN: none of that name. */
    public float lever(String name) {
        return Float.NaN;
    }

    /** Construction drones on a rail car's racks. */
    public int dronesAboard() {
        return 0;
    }

    /** Turns a rail car's cutting head has made. */
    public float drillTurned(float partialTick) {
        return 0;
    }

    /** Share a rail car's current collector is raised. */
    public float collectorRaised(float partialTick) {
        return 0;
    }

    /** Degrees a rail car's boom is raised. */
    public float boomAngle(float partialTick) {
        return 0;
    }

    /** Share a rail car's boom clamps are forced open. */
    public float erectorJaws(float partialTick) {
        return 0;
    }

    /** Share a rail car's passenger doors are open. */
    public float doorsOpened(float partialTick) {
        return 0;
    }

    /** Degrees a rail car's bogie, 0 front, 1 rear, is turned under it. */
    public float bogieTurned(int bogie, float partialTick) {
        return 0;
    }

    /** A free seat with its hatch open that {@code entity} {@link #mayBoard}. */
    public boolean mayBoard(Entity entity) {
        return seats.stream().anyMatch(seat -> seat.passengerId == -1 && hatchOpen(seat) && mayBoard(entity, seat));
    }

    /** Every cab shut and the free seat nearest {@code player} in one: a click must not land them on the load bed. */
    private boolean nearestSeatShut(Player player) {
        Seat nearest = null;
        double best = Double.MAX_VALUE;
        for (Seat seat : seats) {
            if (seat.passengerId != -1 || seat.partUnit.isDetached()) {
                continue;
            }
            if (!seat.partUnit.doors().isEmpty() && mayBoard(player, seat)) {
                return false;
            }
            double distance = seat.partUnit.worldPosition(seat.partUnit.getSeatOffset()).distanceToSqr(player.getEyePosition());
            if (distance < best) {
                best = distance;
                nearest = seat;
            }
        }
        return nearest != null && !doorOpen(nearest);
    }

    /** Other end of a {@code turn_out} pair, or null. */
    @Nullable
    public Seat turnPartner(Seat seat) {
        for (Seat other : seats) {
            if (seat.partUnit.turnOut() == other.partUnit || other.partUnit.turnOut() == seat.partUnit) {
                return other;
            }
        }
        return null;
    }

    /** Boards {@code seatIndex} (free, hatch open, {@link #mayBoard}) instead of the default pick; -1 => default pick. */
    public boolean board(LivingEntity rider, int seatIndex) {
        if (seatIndex != -1 && (seatIndex < 0 || seatIndex >= seats.size() || seats.get(seatIndex).passengerId != -1
                || !hatchOpen(seats.get(seatIndex)) || !mayBoard(rider, seats.get(seatIndex)))) {
            return false;
        }
        requestedSeat = seatIndex;
        try {
            return rider.startRiding(this);
        } finally {
            requestedSeat = -1;
        }
    }

    /** Server: {@code rider} into the free seat {@code seatIndex}, no hatch or reach asked. */
    public boolean reboard(LivingEntity rider, int seatIndex) {
        requestedSeat = seatIndex;
        try {
            return rider.startRiding(this, true);
        } finally {
            requestedSeat = -1;
        }
    }

    public void onEnterVehicle(LivingEntity livingEntity) {
        if (!level().isClientSide()) {
            remoteRole.entered(livingEntity);
            Seat targetSeat = requestedSeat >= 0 ? seats.get(requestedSeat) : null;
            // Reachable through an entry first; forced mounts (/ride) take any open seat.
            for (boolean reach : new boolean[]{true, false}) {
                if (targetSeat == null && drivingSeat() == null) {
                    // First aboard takes the wheel, not the gun that happens to be seat 0 (Centauro: turret).
                    targetSeat = seats.stream()
                            .filter(seat -> seat.passengerId == -1 && hatchOpen(seat) && (!reach || mayBoard(livingEntity, seat))
                                    && CrewRules.roles(seat).contains(CrewRole.DRIVER))
                            .findFirst().orElse(null);
                }
                if (targetSeat == null) {
                    targetSeat = seats.stream()
                            .filter(seat -> seat.passengerId == -1 && hatchOpen(seat) && (!reach || mayBoard(livingEntity, seat)))
                            .findFirst().orElse(null);
                }
            }
            if (targetSeat == null) {
                return;
            }
            targetSeat.partUnit.setOwner(livingEntity);
            targetSeat.passengerId = livingEntity.getId();
            closeFor(targetSeat);
            doorsBehind.boarded(livingEntity, targetSeat);
            if (CrewRules.drives(this, targetSeat)) {
                partUnits.forEach(partUnit -> {
                    // Entries: DoorsBehind, else the rest of the crew is shut out.
                    if (partUnit instanceof DoorUnit doorUnit && !entries.contains(doorUnit) && mayClose(doorUnit, null)) {
                        doorUnit.setOn(false);
                    }
                });
            }
            refreshDriver();
            PacketDistributor.sendToPlayersTrackingEntity(this, new ServerVehicleSeatsChange(this));
        }
        livingEntity.setSprinting(false);
    }

    public void onLeaveVehicle(LivingEntity pPassenger) {
        if (!level().isClientSide()) {
            Optional<Seat> ownSeat = seats.stream().filter(seat -> seat.passengerId == pPassenger.getId()).findFirst();
            if (!ownSeat.isPresent()) {
                return;
            }
            Seat seat = ownSeat.get();
            seat.partUnit.setOwner(null);
            seat.passengerId = -1;
            refreshDriver();
            PacketDistributor.sendToPlayersTrackingEntity(this, new ServerVehicleSeatsChange(this));
        } else {
            onClientLeaveVehicle(pPassenger);
        }
    }

    @OnlyIn(Dist.CLIENT)
    public void onClientLeaveVehicle(LivingEntity pPassenger) {
        LocalVehiclePlayer instance = LocalVehiclePlayer.instance();
        if (pPassenger == instance.getPlayer() && instance.toLeave) {
            instance.toSeat(null, this);
            if (warningReceiver != null) {
                warningReceiver.clear();
            }
        }
    }

    /**
     * Seat {@code hatch} of the seat left or taken closed => opened (jammed => refused) and the move queued until its
     * clip has run out; false until then.
     */
    public boolean changeSeat(LivingEntity pPassenger, int toSeatIndex) {
        if (toSeatIndex < 0 || toSeatIndex >= seats.size() || seats.get(toSeatIndex).passengerId != -1) {
            return false;
        }
        Seat to = seats.get(toSeatIndex);
        if (zoneBlocks(to)) {
            return false;
        }
        Seat from = seats.stream().filter(seat -> seat.passengerId == pPassenger.getId()).findFirst().orElse(null);
        Seat cab = crossed(from, to);
        if (hatchOpen(to) && (from == null || hatchOpen(from)) && (cab == null || doorOpen(cab))) {
            pendingSeats.remove(pPassenger.getId());
            return moveSeat(pPassenger, toSeatIndex);
        }
        if (cab != null && !doorOpen(cab) && cab.partUnit.doors().stream().noneMatch(SwitchableUnit::isOn)) {
            SwitchableUnit<?> door = cab.partUnit.doors().get(0);
            if (!mayOpen(door, pPassenger instanceof Player player ? player : null)) {
                return false;
            }
            door.setOn(true);
        }
        for (Seat seat : from == null ? List.of(to) : List.of(from, to)) {
            SwitchableUnit<?> hatch = seat.partUnit.hatch();
            if (hatch != null && hatch.isDestroyed()) {
                if (pPassenger instanceof Player player) {
                    player.displayClientMessage(Component.translatable("door.combinedassault.jammed"), true);
                }
                return false;
            }
        }
        for (Seat seat : from == null ? List.of(to) : List.of(from, to)) {
            if (seat.partUnit.hatch() != null) {
                seat.partUnit.hatch().setOn(true);
            }
        }
        pendingSeats.put(pPassenger.getId(), toSeatIndex);
        return false;
    }

    /** Queued moves: passenger gone / target taken / hatch closed again => dropped; all hatches open => moved. */
    private void tickPendingSeats() {
        Iterator<Map.Entry<Integer, Integer>> it = pendingSeats.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Integer> entry = it.next();
            Seat to = seats.get(entry.getValue());
            Entity passenger = level().getEntity(entry.getKey());
            Seat from = seats.stream().filter(seat -> seat.passengerId == entry.getKey()).findFirst().orElse(null);
            if (!(passenger instanceof LivingEntity living) || living.getVehicle() != this || to.passengerId != -1
                    || to.partUnit.hatch() != null && !to.partUnit.hatch().isOn()
                    || from != null && from.partUnit.hatch() != null && !from.partUnit.hatch().isOn()
                    || crossed(from, to) != null && !doorOpen(crossed(from, to))
                    && crossed(from, to).partUnit.doors().stream().noneMatch(SwitchableUnit::isOn)) {
                it.remove();
            } else if (hatchOpen(to) && (from == null || hatchOpen(from))
                    && (crossed(from, to) == null || doorOpen(crossed(from, to)))) {
                it.remove();
                moveSeat(living, entry.getValue());
            }
        }
    }

    /** Turning in ({@code to}'s {@code turn_out} = left seat) closes that hatch unless another occupied seat has it. */
    private boolean moveSeat(LivingEntity pPassenger, int toSeatIndex) {
        Optional<Seat> ownSeat = seats.stream().filter(seat -> seat.passengerId == pPassenger.getId()).findFirst();
        if (ownSeat.isPresent()) {
            Seat seat = ownSeat.get();
            seat.partUnit.setOwner(null);
            seat.passengerId = -1;
        }
        Seat toSeat = seats.get(toSeatIndex);
        toSeat.partUnit.setOwner(pPassenger);
        toSeat.passengerId = pPassenger.getId();
        closeFor(toSeat);
        doorsBehind.seated(toSeat);
        Seat cab = crossed(ownSeat.orElse(null), toSeat);
        if (cab != null) {
            doorsBehind.crossed(cab);
        }
        if (ownSeat.isPresent() && toSeat.partUnit.turnOut() == ownSeat.get().partUnit) {
            SwitchableUnit<?> hatch = ownSeat.get().partUnit.hatch();
            if (seats.stream().noneMatch(seat -> seat.passengerId != -1 && seat.partUnit.hatch() == hatch)) {
                hatch.setOn(false);
            }
        }
        refreshDriver();
        toSeat.partUnit.applySeatRot(pPassenger);
        PacketDistributor.sendToPlayersTrackingEntity(this, new ServerVehicleSeatsChange(this));
        return true;
    }

    @OnlyIn(Dist.CLIENT)
    private void setSeats(int[] ids) {
        LocalVehiclePlayer instance = LocalVehiclePlayer.instance();
        // -2: a replay server reads spawn data too, before there is a player
        int self = level().isClientSide ? instance.getPlayer().getId() : -2;
        List<Integer> passengerIdsBySeat = new ArrayList<>();
        for (int id : ids) {
            passengerIdsBySeat.add(id);
        }
        if (seats.stream().anyMatch(seat -> seat.passengerId == self) && !passengerIdsBySeat.contains(self)) {
            instance.toLeave = true;
        }
        for (int index = 0; index < passengerIdsBySeat.size(); index += 1) {
            Seat seat = seats.get(index);
            Integer id = passengerIdsBySeat.get(index);
            if (id != -1) {
                seat.partUnit.setOwnerId(id);
                seat.passengerId = id;
                if (seat.passengerId == self) {
                    instance.toSeat(seat, this);
                }
            } else {
                seat.partUnit.setOwner(null);
                seat.passengerId = -1;
            }
        }
        Seat driving = drivingSeat();
        if (driving != null) {
            operatorChannel.setId(driving.passengerId);
        } else {
            operatorChannel.set(null);
        }
    }

    @Nullable
    private Seat drivingSeat() {
        for (Seat seat : seats) {
            if (seat.passengerId != -1 && CrewRules.drives(this, seat)) {
                return seat;
            }
        }
        return null;
    }

    /** Server: operator = occupant of {@link #drivingSeat()}. */
    private void refreshDriver() {
        Seat driving = drivingSeat();
        LivingEntity driver = driving != null && level().getEntity(driving.passengerId) instanceof LivingEntity living
                ? living : null;
        if (driver != operatorChannel.get()) {
            operatorChannel.set(driver);
            if (driver != null) {
                toggleEngine(true);
            }
        }
    }

    public static boolean active(Player player) {
        return player.isAlive() && !player.isSpectator();
    }

    public boolean aboard(Player player) {
        return player.getVehicle() == this && active(player);
    }

    /** Box inflate, not flat distance: reach must scale with hull, or carrier deck's far end is unreachable. */
    public boolean inReach(Player player) {
        return active(player) && getBoundingBox().inflate(REACH).contains(player.getEyePosition());
    }

    /** Blocks {@code moving}'s client copy may lead/trail the server's: travel over (RTT + unconsumed inputs + 2) ticks + 2. */
    public static double lagSlack(ServerPlayer player, Entity moving) {
        int queued = moving instanceof AbstractVehicle vehicle && vehicle.operatorChannel.get() == player
                ? vehicle.operatorChannel.queued() : 0;
        double travel = Math.max(moving.getDeltaMovement().length(), moving.position().distanceTo(new Vec3(moving.xo, moving.yo, moving.zo)));
        return travel * (player.connection.latency() / 50.0 + queued + 2) + 2;
    }

    public boolean nearHull(ServerPlayer player, Vec3 point) {
        return getBoundingBox().inflate(lagSlack(player, this)).contains(point);
    }

    public void onCommand(VehicleCommand command, Player player) {
        switch (command) {
            case VehicleCommand.Leave l -> player.stopRiding();
            case VehicleCommand.Engine e -> toggleEngine(null);
            case VehicleCommand.ChangeSeat c -> changeSeat(player, c.seat());
            case VehicleCommand.Radar r -> RadarUnit.toggle(this, player);
            case VehicleCommand.TogglePart t -> {
                if (t.partIndex() >= 0 && t.partIndex() < getPartUnits().size()
                        && getPartUnits().get(t.partIndex()) instanceof SwitchableUnit<?> unit
                        && mayClose(unit, player) && mayOpen(unit, player)) {
                    unit.setOn(!unit.isOn());
                }
            }
            case VehicleCommand.Lock k -> {
                PartUnit<?> partUnit = getOwnOperatorUnit(player);
                if (partUnit instanceof WeaponUnit weaponUnit && CrewRules.mayOperate(player, weaponUnit)
                        && (weaponUnit.getLockSensorType() != WeaponUnitData.LockSensorType.RF
                        || weaponUnit.getMainRadarUnit() != null && weaponUnit.getMainRadarUnit().mayLock(k.entityId()))) {
                    weaponUnit.setLockedEntity(SimTargets.resolve((ServerPlayer) player, k.entityId()));
                }
            }
            default -> {
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void onServerVehicleSeatsChange(ServerVehicleSeatsChange message) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (level.getEntity(message.vehicleEntityId) instanceof AbstractVehicle vehicle) {
            vehicle.setSeats(message.passengerIdsBySeat);
        }
    }

    @Override
    protected boolean canAddPassenger(@NotNull Entity pPassenger) {
        return mayBoard(pPassenger);
    }

    @Override
    public InteractionResult interact(Player pPlayer, InteractionHand pHand) {
        // Client PASS => the held item's own use runs too (a creative WFLib missile launches at the vehicle).
        if (this.level().isClientSide() && pHand == InteractionHand.MAIN_HAND
                && (MissileHolderUnit.couldLoad(this, pPlayer.getItemInHand(pHand))
                || MissileHolderUnit.podHolder(this, pPlayer.getItemInHand(pHand)) != null)) {
            return InteractionResult.SUCCESS;
        }
        if (!isDestroyed() && pPlayer.getItemInHand(pHand).is(BallisticsContent.FIRE_EXTINGUISHERS)) {
            return FireContacts.extinguisher(this, pPlayer, pHand);
        }
        if (remoteRole.operated()) {
            return remoteRole.interact(pPlayer, pHand);
        }
        if (!this.level().isClientSide()) {
            if (isDestroyed()) {
                this.openCustomInventoryScreen(pPlayer);
                return InteractionResult.SUCCESS;
            }
            if (pHand == InteractionHand.MAIN_HAND) {
                ItemStack itemStack = pPlayer.getItemInHand(pHand);
                if (itemStack.getItem() instanceof VehicleItem) {
                    return InteractionResult.PASS;
                }
                if (pPlayer.isShiftKeyDown() && itemStack.isEmpty()) {
                    // A mounted vehicle answers this gesture by coming off as an item; it is the only way off.
                    if (VehicleMounts.pickUp(pPlayer, this)) {
                        return InteractionResult.SUCCESS;
                    }
                    // Otherwise it opens the hold. Deliberately narrow: the same click without
                    // sneaking still boards, which is the gesture every existing vehicle expects.
                    if (hasContainer()) {
                        this.openCustomInventoryScreen(pPlayer);
                        return InteractionResult.SUCCESS;
                    }
                }
                if (itemStack.getItem() instanceof VehicleSpawnItem
                        && VehicleMounts.place(this, pPlayer, itemStack)) {
                    return InteractionResult.SUCCESS;
                }
                if (CargoParachuteItem.tryFit(this, pPlayer, itemStack)) {
                    return InteractionResult.SUCCESS;
                }
                if (VehicleRefuelInteraction.handle(this, pPlayer, pHand, itemStack)) {
                    return InteractionResult.SUCCESS;
                }
                if (MissileHolderUnit.trySeatPod(this, pPlayer, itemStack) || MissileHolderUnit.tryLoad(this, itemStack)) {
                    return InteractionResult.SUCCESS;
                }
                if (pPlayer instanceof ServerPlayer breacher && VehicleBreach.start(breacher, this)) {
                    return InteractionResult.SUCCESS;
                }
                if (nearestSeatShut(pPlayer)) {
                    pPlayer.displayClientMessage(Component.translatable("seat.combinedassault.door_shut"), true);
                    return InteractionResult.SUCCESS;
                }
                if (VehicleLock.check(this, pPlayer) && pPlayer.startRiding(this)) {
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @OnlyIn(Dist.CLIENT)
    public Vec3 thirdPersonPosition(float partialTick) {
        return thirdPersonPosition(partialTick, thirdPersonOffset());
    }

    @OnlyIn(Dist.CLIENT)
    public Vector3f thirdPersonOffset() {
        return (isViewZoomed() ? getViewInfo().thirdPersonCenterOffsetZoomed : getViewInfo().thirdPersonCenterOffset).toVector3f();
    }

    @OnlyIn(Dist.CLIENT)
    public Vec3 thirdPersonPosition(float partialTick, Vector3f offset) {
        Matrix3f axisRollMat = new Matrix3f();
        Quaternionf q = new Quaternionf();
        float vehicleYRot = partialTick == 1.0F ? this.getYRot() : this.getViewYRot(partialTick);
        q.rotateY(Math.toRadians(-vehicleYRot));
        q.get(axisRollMat);
        Vector3f rotPos = axisRollMat.transform(new Vector3f(offset));
        return position(partialTick).add(new Vec3(rotPos.x, rotPos.y, rotPos.z));
    }

    @OnlyIn(Dist.CLIENT)
    public double thirdPersonDistance(float cameraXRot) {
        double distance = isViewZoomed()
                ? getViewInfo().thirdPersonDistanceZoomed
                : getViewInfo().thirdPersonDistance;
        if (!isViewZoomed()) {
            distance = Math.max(0, distance - cameraXRot / 90 * getViewInfo().thirdPersonCenterOffset.y);
        }
        return distance;
    }

    @NotNull
    @Override
    public Vec3 getDismountLocationForPassenger(@NotNull LivingEntity pPassenger) {
        Vec3 anchor = anchors.release(pPassenger);
        if (anchor != null) {
            return anchor;
        }
        Vec3 at = dismountLocations.getOrDefault(pPassenger, super.getDismountLocationForPassenger(pPassenger));
        // Low door pivot - eye/2, slope => feet in terrain: lift <= 3 m to first block-free stance.
        AABB box = pPassenger.getDimensions(Pose.STANDING).makeBoundingBox(at);
        for (int i = 0; i <= 12; i++) {
            if (level().noBlockCollision(pPassenger, box.move(0, i * 0.25, 0))) {
                return at.add(0, i * 0.25, 0);
            }
        }
        return at;
    }

    /** Remote operator (ride-inventory key from a UAV) => refused; storage is reached on foot (hull node). */
    @Override
    public void openCustomInventoryScreen(@NotNull Player player) {
        if (getDetachedBodyAnchor(player) == null && (level().isClientSide() || VehicleLock.check(this, player))) {
            super.openCustomInventoryScreen(player);
        }
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return super.stillValid(player) && inReach(player) && VehicleLock.permits(this, player);
    }

    /** UAV riders are remote (parked body at its anchor): stand. */
    @Override
    public boolean shouldRiderSit() {
        return !remoteRole.operated() && super.shouldRiderSit();
    }

    @Override
    public boolean isDetachedBodyActive() {
        return !anchors.isEmpty();
    }

    @Nullable
    @Override
    public Vec3 getDetachedBodyAnchor(Entity operator) {
        return operator == null ? null : anchors.get(operator);
    }

    @Override
    public void setDetachedBodyAnchor(Entity operator, @Nullable Vec3 anchor) {
        if (operator != null) {
            anchors.set(operator, anchor);
        }
    }

    @Override
    public void clearDetachedBodyAnchors() {
        anchors.clear();
    }

    @Override
    public Collection<Entity> getDetachedOperators() {
        return anchors.operators();
    }

    @Override
    protected void positionRider(@NotNull Entity pPassenger, Entity.MoveFunction pCallback) {
        Vec3 anchor = getDetachedBodyAnchor(pPassenger);
        if (anchor != null) {
            pCallback.accept(pPassenger, anchor.x, anchor.y, anchor.z);
            return;
        }
        if (!(pPassenger instanceof LivingEntity living)) {
            super.positionRider(pPassenger, pCallback);
            return;
        }
        PartUnit<?> partUnit = getOwnOperatorUnit(living);
        if (partUnit != null) {
            Vec3 pos = partUnit.worldSeatPosition();
            pCallback.accept(pPassenger, pos.x, pos.y, pos.z);
        } else {
            super.positionRider(pPassenger, pCallback);
        }
    }

    public LivingEntity getDriver() {
        return operatorChannel.get();
    }

    @Override
    public LivingEntity getControllingPassenger() {
        if (level().isClientSide()) {
            return null;
        } else {
            return getDriver();
        }
    }

    public PartUnit<?> getOwnOperatorUnit(LivingEntity pPassenger) {
        if (pPassenger == null) {
            return null;
        }
        int id = pPassenger.getId();
        for (int i = 0; i < seats.size(); i++) {
            Seat seat = seats.get(i);
            if (seat.passengerId == id) {
                return seat.partUnit;
            }
        }
        return null;
    }

    public List<PartUnit<?>> getPartUnits() {
        return partUnits;
    }

    public Optional<PartUnit<?>> getPartUnit(int index) {
        if (index >= 0 && index < partUnits.size()) {
            return Optional.of(partUnits.get(index));
        }
        return Optional.empty();
    }

    public DoorUnit getNearestDoorUnit(LivingEntity livingEntity) {
        PartUnit<?> seatUnit = getOwnOperatorUnit(livingEntity);
        double minDistance = Double.MAX_VALUE;
        DoorUnit nearestDoorUnit = null;
        for (PartUnit<?> partUnit : getPartUnits()) {
            if (partUnit instanceof DoorUnit doorUnit) {
                if (doorUnit.getSeatUnitOfDoor() != null && doorUnit.getSeatUnitOfDoor() == seatUnit) {
                    return doorUnit;
                }
                double distance = partUnit.worldPosition(partUnit.getPivotOffset()).distanceTo(livingEntity.position());
                if (distance < minDistance) {
                    minDistance = distance;
                    nearestDoorUnit = doorUnit;
                }
            }
        }
        return nearestDoorUnit;
    }

    public Optional<PartUnit<?>> getPartUnit(String id) {
        return Optional.ofNullable(partUnitMap.get(id));
    }

    public CamoLayer getCamoLayer() {
        return camoLayer;
    }

    public AddonArmorLayer addonArmor() {
        return addonArmor;
    }

    /**
     * Cheaper than the dirty-flag full resync next tick; the only reason to call it. A caller that
     * just mutates the layer and returns is still correct, just pays for the whole layer.
     */
    public void broadcastCamo(CamoAction action) {
        if (level().isClientSide()) {
            return;
        }
        PacketDistributor.sendToPlayersTrackingEntity(this, new ServerCamoAction(action));
        camoLayer.markClean();
    }

    public List<SuspensionUnit<?>> getSuspensionUnits() {
        return suspensionUnits;
    }

    public boolean hasSuspension() {
        return !suspensionUnits.isEmpty();
    }

    /** A suspension unit attached and intact. All gone => rigid hull: belly carries it with Coulomb drag. */
    public boolean hasRunningGear() {
        for (int i = 0, size = suspensionUnits.size(); i < size; i++) {
            if (suspensionUnits.get(i).isActive()) {
                return true;
            }
        }
        return false;
    }

    public Map<String, DecorationUnit> getDecorationUnits() {
        return decorationUnits;
    }

    @OnlyIn(Dist.CLIENT)
    public HashSet<BulletHoleParticle> getBulletHoleParticles() {
        if (bulletHoleParticles == null) {
            bulletHoleParticles = new HashSet<>();
        }
        return bulletHoleParticles;
    }

    public List<VehicleCubeOBB> getVehicleCubeOBBs() {
        return vehicleCubeOBBs;
    }

    /** Called once per solved step; false => this step's contact impact does no damage. */
    protected boolean impactsHurt() {
        return true;
    }

    /** m/s of contact velocity change below which an impact does no damage. */
    public float impactSpeedThreshold() {
        if (defenseStats.impactSpeedThreshold != null) {
            return defenseStats.impactSpeedThreshold;
        }
        return this instanceof FixedWingVehicle || this instanceof RotaryWingVehicle ? 5 : 10;
    }

    /** Null: no clip drives a part. */
    @Nullable
    public PartClipTracks clipTracks() {
        return clipTracks;
    }

    /** Clip tracks run to their targets now, then frames, hit poses and groups refreshed: no world tick. */
    public void settleClips() {
        if (clipTracks != null) {
            int version;
            do {
                version = clipTracks.version();
                clipTracks.tick();
            } while (clipTracks.version() != version);
            if (clipFrames != null) {
                clipFrames.refresh();
            }
            if (hits != null) {
                hits.refreshClips();
            }
        }
        updateOBBs();
    }

    /** Hit geometry from the display model, or null: structure boxes are the hit surface. */
    @Override
    @Nullable
    public VehicleHits hits() {
        return hits;
    }

    /** Pose of indexed group {@code index} as of the last {@link #updateOBBs}: vehicle frame. */
    public Quaternionf groupRotation(int index) {
        return groupRotation[index];
    }

    public Vector3f groupOffset(int index) {
        return groupOffset[index];
    }

    public VehicleCubeOBB getMainCubeOBB() {
        return mainCubeOBB;
    }

    public double getStructureLength() {
        return structureLength;
    }

    public float getXRot() {
        return this.xRot;
    }

    public void setXRot(float rot) {
        if (!level().isClientSide()) {
            this.entityData.set(X_ROT, rot, true);
        }
        this.xRot = rot;
    }

    public float getYRot() {
        return this.yRot;
    }

    public void setYRot(float rot) {
        if (!level().isClientSide()) {
            this.entityData.set(Y_ROT, rot, true);
        }
        this.yRot = rot;
    }

    public float getZRot() {
        return this.zRot;
    }

    public void setZRot(float rot) {
        this.zRot = rot;
        if (!level().isClientSide()) {
            this.entityData.set(Z_ROT, this.zRot, true);
        }
    }

    public float getViewXRot(float pPartialTicks) {
        return VehiclePose.angle(xRotO, getXRot(), pPartialTicks);
    }

    public float getViewYRot(float pPartialTicks) {
        return VehiclePose.yaw(yRotO, getYRot(), pPartialTicks);
    }

    public float getViewZRot(float pPartialTicks) {
        return VehiclePose.angle(zRotO, getZRot(), pPartialTicks);
    }

    public Quaternionf rotYXZ(float partialTick) {
        return VehiclePose.rotation(yRotO, xRotO, zRotO, yRot, xRot, zRot, partialTick);
    }

    @Override
    public Quaternionf rotYXZ() {
        return new Quaternionf(rotYXZShared());
    }

    /** The composed rotation without the defensive copy. Read-only; shared until a rotation field changes. */
    public Quaternionf rotYXZShared() {
        return rotation.of(yRot, xRot, zRot);
    }

    public Vec3 position(float partialTick) {
        return partialTick == 1.0F ? position() : VehiclePose.position(new Vec3(xo, yo, zo), position(), partialTick);
    }

    public Vector3f[] axes() {
        Vector3f[] axes = new Vector3f[]{
                new Vector3f(1, 0, 0),
                new Vector3f(0, 1, 0),
                new Vector3f(0, 0, 1)};
        Quaternionf rotation = rotYXZ();
        rotation.transform(axes[0]);
        rotation.transform(axes[1]);
        rotation.transform(axes[2]);
        return axes;
    }

    public Vec3 relativeRotPos(Vec3 worldPos, boolean reverse) {
        Vec3 center = position().add(centerOffset);
        return relativeRotDirection(worldPos.subtract(center), reverse).add(center);
    }

    public Vec3 relativeRotDirection(Vec3 worldDirection, boolean reverse) {
        Quaternionf q = rotYXZ();
        Matrix3f axisRollMat = new Matrix3f();
        q.get(axisRollMat);
        if (reverse) {
            axisRollMat = axisRollMat.transpose();
        }
        return new Vec3(axisRollMat.transform(worldDirection.toVector3f()));
    }

    public abstract void shoot(int partUnitIndex, int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator);

    public float getEnergy() {
        float amount = entityData.get(ENERGY);
        if (amount == 0 && freeEnergy()) {
            amount = Float.MIN_VALUE;
        }
        return amount;
    }

    /** An empty tank or battery still drives it. */
    protected final boolean freeEnergy() {
        return !EnergySystem.active() || EnergyConfig.get().infiniteFuel();
    }

    public void setEnergy(float amount) {
        entityData.set(ENERGY, amount);
        // Anything crediting energy without naming a fluid (command, creative, old save) still
        // gets a tank holding something: the no-mixing rule needs a subject.
        if (EnergySystem.active() && amount > 0 && !level().isClientSide() && !isElectric() && fuelId().isEmpty()) {
            setFuelFluid(fuelSpec().defaultFuel());
        }
        refreshMass();
    }

    public void refreshMass() {
        if (!level().isClientSide()) {
            entityData.set(CARGO_MASS, (float) (cargoMass.kilograms() * cargoMassPerKg)
                    + (cargoHold == null ? 0 : cargoHold.mass()) + mountedMass());
        }
        physicsEngine.mass = unladenMass() + entityData.get(CARGO_MASS);
    }

    /** Curb + fuel (electric: full battery) + fitted parts. */
    public float unladenMass() {
        float stored = isElectric() ? energyInfo.capacityUnits() : getEnergy();
        return curbWeight + stored + entityData.get(PART_MASS);
    }

    private float mountedMass() {
        float mass = 0;
        for (AbstractVehicle child : harnessedVehicles) {
            if (VehicleHarness.isMounted(child)) {
                mass += child.physicsEngine.mass;
            }
        }
        return mass;
    }

    /** Physics kg carried: hold items + stowed vehicles + mounted vehicles. */
    public float cargoMass() {
        return entityData.get(CARGO_MASS);
    }

    /** mass / unladen, >= 1: divides kinematic accelerations and turn rates declared unladen. */
    public double load() {
        return 1 + cargoMass() / Math.max(1.0E-3, unladenMass());
    }

    /** Cargo / {@link #maxPayload}; 0 without a limit. */
    public double overload() {
        return maxPayload > 0 ? cargoMass() / maxPayload : 0;
    }

    /** Engine output share: 1 up to {@link #maxPayload}, then 1 / overload^2. Sites keep their own power rounding x this:
     * terrain_humvee_hill flips on a 1-ULP power change. */
    public double strain() {
        double over = overload();
        return over > 1 ? 1 / (over * over) : 1;
    }

    @Nullable
    public VehicleMounts.Pending pendingMount() {
        return pendingMount;
    }

    public void setPendingMount(@Nullable VehicleMounts.Pending pending) {
        this.pendingMount = pending;
    }

    /** Kilograms in the hold as of the last recount. */
    public double cargoKilograms() {
        return cargoMass.kilograms();
    }

    @Override
    protected void onContentsChanged() {
        cargoMass.markDirty();
    }

    public float addEnergy(float amount) {
        float fuel = rawEnergy();
        float space = energyInfo.capacityUnits() - fuel;
        if (fuelId().isEmpty() && amount > 0) {
            setFuelFluid(fuelSpec().defaultFuel());
        }
        if (space > amount) {
            setEnergy(fuel + amount);
            return 0;
        } else {
            setEnergy(energyInfo.capacityUnits());
            return amount - space;
        }
    }

    /** Energy as stored, without the infinite-fuel config's stand-in for an empty tank. */
    public float rawEnergy() {
        return entityData.get(ENERGY);
    }

    /** What {@link #rawEnergy} is when full. */
    public float maxEnergy() {
        return energyInfo.capacityUnits();
    }

    public boolean isElectric() {
        return energyInfo.isElectric();
    }

    public boolean hasBatterySlot() {
        return energyInfo.batterySlot;
    }

    /** Battery, target settings, live modes on own screen ({@link #openCustomInventoryScreen}) => probe omits them; mode row = on/off. */
    public boolean ownScreen() {
        return false;
    }

    public ItemStack batteryItem() {
        return batteryItem;
    }

    public void setBatteryItem(ItemStack stack) {
        this.batteryItem = stack;
    }

    public void setEnergyInfo(EnergyInfo info) {
        this.energyInfo = info;
        this.fuelSpec = FuelSpec.of(info);
        this.cachedFuelId = null;
        this.cargoTank = info.cargoTank == null ? null : new VehicleCargoTank(info.cargoTank);
    }

    public FuelSpec fuelSpec() {
        if (fuelSpec == null) {
            fuelSpec = FuelSpec.of(energyInfo);
        }
        return fuelSpec;
    }

    public String fuelId() {
        return entityData.get(FUEL);
    }

    /** The fluid in the tank, or EMPTY. */
    public Fluid fuelFluid() {
        return FuelSpec.fluidOf(fuelId());
    }

    public void setFuelFluid(Fluid fluid) {
        ResourceLocation id = FuelSpec.idOf(fluid);
        String key = id == null ? "" : id.toString();
        if (!key.equals(fuelId())) {
            entityData.set(FUEL, key);
        }
    }

    /** Range multiplier of the fuel on board. Memoised, because it is read every tick. */
    public float fuelEfficiency() {
        String id = fuelId();
        if (!id.equals(cachedFuelId)) {
            cachedFuelId = id;
            cachedFuelEfficiency = fuelSpec().efficiencyOf(id);
        }
        return cachedFuelEfficiency;
    }

    /** Energy units burnt per tick at full power: fuel efficiency, x {@link #load}. */
    public float burnPerTick() {
        float efficiency = isElectric() ? 1f : fuelEfficiency();
        float burn = efficiency <= 0 ? energyInfo.energyConsumptionPerTick : energyInfo.energyConsumptionPerTick / efficiency;
        return (float) (burn * load());
    }

    /** Hose-fed bulk tank ({@code energy_info.cargo_tank}), null when undeclared. */
    @Nullable
    public VehicleCargoTank cargoTank() {
        return cargoTank;
    }

    private void syncCargo() {
        if (cargoTank != null) {
            CompoundTag now = cargoTank.save();
            if (!now.equals(entityData.get(CARGO))) {
                entityData.set(CARGO, now);
            }
        }
    }

    /** Client-safe cargo contents; empty when none. */
    public net.neoforged.neoforge.fluids.FluidStack cargoTankView() {
        CompoundTag tag = entityData.get(CARGO);
        net.minecraft.world.level.material.Fluid fluid = FuelSpec.fluidOf(tag.getString("Fluid"));
        return fluid == net.minecraft.world.level.material.Fluids.EMPTY ? net.neoforged.neoforge.fluids.FluidStack.EMPTY
                : new net.neoforged.neoforge.fluids.FluidStack(fluid, Math.max(1, tag.getInt("Amount")));
    }

    public VehicleFuelTank fuelTank() {
        return fuelTank;
    }

    /** Fuel + spray pod + cargo tanks; null when the vehicle has none. */
    @Nullable
    public VehicleFluids fluids() {
        return isElectric() && cargoTank == null && fluids.pods().isEmpty() ? null : fluids;
    }

    public VehicleEnergyBuffer energyBuffer() {
        return energyBuffer;
    }

    /**
     * Credits FE directly, ignoring the per-tick charge rate.
     * @return FE taken
     */
    public int addCharge(int fe) {
        if (!isElectric() || fe <= 0) {
            return 0;
        }
        int room = energyInfo.feCapacity() - energyBuffer.getEnergyStored();
        int accepted = Math.min(fe, room);
        if (accepted <= 0) {
            return 0;
        }
        setEnergy(rawEnergy() + (float) accepted / energyInfo.fePerUnit());
        return accepted;
    }

    public ViewInfo getViewInfo() {
        return viewInfo;
    }

    public boolean isViewZoomed() {
        return viewZoomed;
    }

    public void toggleViewZoom() {
        viewZoomed = !viewZoomed;
    }

    public float getPower() {
        return entityData.get(POWER);
    }

    public void setPower(float power) {
        entityData.set(POWER, power);
    }

    public float getEngineSpeed() {
        return entityData.get(ENGINE_SPEED);
    }

    public void setEngineSpeed(float engineSpeed) {
        entityData.set(ENGINE_SPEED, engineSpeed);
    }

    public boolean hasPower() {
        return getPower() > 20;
    }

    public void toggleEngine(Boolean on) {
        boolean want = on == null ? !isEngineOn() : on;
        entityData.set(ENGINE_ON, want && VehicleSystems.engineWorks(this));
    }

    public boolean isEngineOn() {
        return entityData.get(ENGINE_ON);
    }

    /** Groups on; destroyed => none. Coupled trailer: the tractor's brake and reversing lamps too. */
    public int lightsOn() {
        if (isDestroyed()) {
            return 0;
        }
        int on = entityData.get(LIGHTS);
        if (towLink != null && towLink.mode() == TowMode.HITCH) {
            on |= towLink.tractor().lightsOn() & (VehicleLight.Kind.BRAKE.bit() | VehicleLight.Kind.REVERSE.bit());
        }
        return on;
    }

    public void toggleLights(VehicleLight.Kind kind) {
        entityData.set(LIGHTS, (byte) (entityData.get(LIGHTS) ^ kind.bit()));
    }

    /** Seats with the sight in IR; destroyed => none. */
    public int irSights() {
        return isDestroyed() ? 0 : entityData.get(IR_SIGHTS);
    }

    public void setIrSight(int seatIndex, boolean on) {
        irSightOwners.put(seatIndex, seats.get(seatIndex).passengerId.intValue());
        int mask = entityData.get(IR_SIGHTS);
        entityData.set(IR_SIGHTS, on ? mask | 1 << seatIndex : mask & ~(1 << seatIndex));
    }

    private void clearVacantIrSights() {
        int mask = entityData.get(IR_SIGHTS);
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int seat = Integer.numberOfTrailingZeros(bits);
            if (seats.get(seat).passengerId != irSightOwners.get(seat)) {
                mask &= ~(1 << seat);
            }
        }
        entityData.set(IR_SIGHTS, mask);
    }

    /** Voice part => its voice; crewed non-UAV hull => CABIN; else none. */
    @Override
    @Nullable
    public RadioVoice radioVoice() {
        for (int i = 0, size = partUnits.size(); i < size; i++) {
            if (partUnits.get(i) instanceof VoicePart part && part.voice() != null) {
                return part.voice();
            }
        }
        return remoteRole.operated() || seats.isEmpty() || isDestroyed() ? null : RadioVoice.CABIN;
    }

    @Override
    public String radioStation() {
        return entityData.get(RADIO);
    }

    @Override
    public void tuneRadio(String station) {
        if (!RadioCarrier.validStation(station)) {
            throw new IllegalArgumentException("radio station " + station);
        }
        entityData.set(RADIO, station);
    }

    public boolean isDestroyed() {
        return entityData.get(DESTROYED);
    }

    /** Last strike, vehicle frame (= model space). Server. */
    @Nullable
    private Vector3f struck;

    public void struckAt(Vec3 world) {
        Vector3f pivot = centerOffset.toVector3f();
        struck = rotYXZ().transformInverse(world.subtract(position()).toVector3f().sub(pivot)).add(pivot);
    }

    /** Strike that destroyed it, vehicle frame (= model space); null while alive or when nothing struck it. */
    @Nullable
    public Vector3f killPoint() {
        Vector3f at = entityData.get(KILL_POINT);
        return at.isFinite() ? new Vector3f(at) : null;
    }

    /** Cannot do what it is for. Per-domain rules in subclasses; independent of {@link #isDestroyed}. */
    public boolean isDisabled() {
        return false;
    }

    /** Destroyed and replaced by a client shard cloud ({@code VehicleShards}): no hitbox of any kind. */
    public final boolean shredded() {
        return isDestroyed() && shredsWhenDestroyed();
    }

    protected boolean shredsWhenDestroyed() {
        return false;
    }

    /** A wreck left alone is removed after this long. */
    protected int wreckTicks() {
        return 20 * 60;
    }

    /** Destroyed now, the sea crushes it: no explosion. */
    public boolean implodes() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return !shredded() && super.isPickable();
    }

    public void setDestroyed() {
        if (cargoHold != null) {
            cargoHold.releaseAll();
        }
        if (!level().isClientSide()) {
            for (AbstractVehicle child : new ArrayList<>(harnessedVehicles)) {
                if (VehicleHarness.isMounted(child)) {
                    VehicleHarness.detach(child, true);
                }
            }
        }
        if (struck != null) {
            this.entityData.set(KILL_POINT, struck);
        }
        this.entityData.set(DESTROYED, true);
        this.setHealth(this.getMaxHealth());
        this.destroyedTick = 0;
    }

    @Override
    public Vec3 getLightProbePosition(float pPartialTicks) {
        if (mainCubeOBB == null) {
            return position();
        }
        return new Vec3(mainCubeOBB.obb().center());
    }

    @Nullable
    public UUID getSide() {
        return side;
    }

    public void setSide(@Nullable UUID side) {
        this.side = side;
    }

    /** Owner (claimed side, else crew team) unset, or {@code player}'s side allied to it. Server. */
    public boolean mayCommand(Player player) {
        UUID owner = ReconOwners.owningEntity(this);
        return owner == null || WarforgeCompat.areFactionsAllied(owner,
                ReconOwners.owningEntity(player));
    }

    @Override
    @Nullable
    public PlayerTeam getTeam() {
        if (!remote) {
            Entity driver = getDriver();
            if (driver == null) {
                return null;
            }
            return driver.getTeam();
        } else {
            return remoteTeam;
        }
    }

    @Override
    public void push(@NotNull Entity pEntity) {
        if (!collision) {
            return;
        }
        if (this.isPassengerOfSameVehicle(pEntity)) {
            return;
        }
        if (pEntity instanceof AbstractVehicle) {
            // PhysicsStep owns vehicle pairs.
            return;
        }
        OBB mainCubeOBB = getMainCubeOBB().obb();
        AABB entityAABB = pEntity.getBoundingBox();
        if (!OBB.isColliding(mainCubeOBB, entityAABB)) {
            return;
        }
        Vec3 contactNormal = new Vec3(mainCubeOBB.calculateMTV(entityAABB));
        if (contactNormal.dot(getDeltaMovement()) <= 0) {
            return;
        }
        impact(pEntity);
    }

    /** Pair answered by hull contact. A deck in reach answers through deck contacts; a hull push on top of them throws the rider off. */
    @Override
    public boolean collidesWith(PhysicsBody other) {
        return !(other instanceof AbstractVehicle vehicle) || hullContacts(vehicle);
    }

    boolean hullContacts(AbstractVehicle vehicle) {
        boolean deck = vehicle.carrierLink().carrier() == this || carrierLink.carrier() == vehicle
                || standsOnDeckOf(vehicle, this) || standsOnDeckOf(this, vehicle);
        return !deck && !carriedBy(this, vehicle) && !carriedBy(vehicle, this) && !TowLinks.overlaps(this, vehicle)
                && !(vehicle instanceof VehiclePart part && part.leaving(this)) && !(this instanceof VehiclePart part && part.leaving(vehicle));
    }

    /** Neighbour gather beyond own bounds: a client's remote vehicle has a 1-block box. */
    private static final double MOUNT_NEIGHBOUR_REACH = 16;
    private final List<RotatableUnit<?>> turnedMounts = new ArrayList<>();

    /**
     * Traverse is kinematic: hull contact sees depth, no motion, and pays it out as spin at the muzzle (Krupp barrel
     * into an M983: Krupp launched 6.7 b/t). A mount turning deeper into another hull holds this tick's pose instead.
     */
    private void holdBlockedMounts() {
        if (!collision || mainCubeOBB == null) {
            return;
        }
        turnedMounts.clear();
        for (int i = 0, size = partUnits.size(); i < size; i++) {
            if (partUnits.get(i) instanceof RotatableUnit<?> mount && mount.turned()) {
                turnedMounts.add(mount);
            }
        }
        if (turnedMounts.isEmpty()) {
            return;
        }
        List<Entity> near = level().getEntities(this, getBoundingBox().inflate(MOUNT_NEIGHBOUR_REACH),
                entity -> entity instanceof AbstractVehicle vehicle && vehicle.getMainCubeOBB() != null
                        && vehicle.collision && hullContacts(vehicle));
        if (near.isEmpty()) {
            return;
        }
        float turned = overlapWith(near);
        if (turned == 0) {
            return;
        }
        for (int i = 0, size = turnedMounts.size(); i < size; i++) {
            turnedMounts.get(i).holdRot();
        }
        updateOBBs();
        if (overlapWith(near) < turned) {
            return;
        }
        for (int i = 0, size = turnedMounts.size(); i < size; i++) {
            turnedMounts.get(i).resumeRot();
        }
        updateOBBs();
    }

    /** Summed piece-pair depth against {@code others}. */
    private float overlapWith(List<Entity> others) {
        List<OBB> own = getOBBs();
        Vector3f axis = new Vector3f();
        float total = 0;
        for (int k = 0, count = others.size(); k < count; k++) {
            List<OBB> theirs = ((AbstractVehicle) others.get(k)).getOBBs();
            for (int i = 0, ownCount = own.size(); i < ownCount; i++) {
                OBB mine = own.get(i);
                for (int j = 0, theirCount = theirs.size(); j < theirCount; j++) {
                    OBB other = theirs.get(j);
                    if (near(mine, other, 0, 0, 0)) {
                        total += Math.max(0, OBB.mtv(mine, 0, 0, 0, other, axis));
                    }
                }
            }
        }
        return total;
    }





    private static boolean near(OBB moving, OBB own, double dx, double dy, double dz) {
        float reach = moving.extents().length() + own.extents().length();
        double cx = own.centerX() - moving.centerX() - dx;
        double cy = own.centerY() - moving.centerY() - dy;
        double cz = own.centerZ() - moving.centerZ() - dz;
        return cx * cx + cy * cy + cz * cz <= reach * reach;
    }





    /** Drive and steering bite: a wheel or track down, or (deck: wheel probes read blocks only) resting upright. */
    public boolean hasTraction() {
        if (!physicsEngine.suspended()) {
            return onGround();
        }
        return physicsEngine.wheelsGrounded()
                || onGround() && mainCubeOBB != null && mainCubeOBB.obb().getAxes()[1].y > 0.5F;
    }



    /** Hull bottom within this of a landing piece's top (its own frame) => the deck owns the pair. */
    private static final double DECK_STAND_REACH = 0.5;

    /**
     * Rider's hull centre over a carrier landing piece, bottom near its top. Covers the tick a woken rider has neither harness
     * nor deck link (refresh runs in its next plan): hull contact there turned boat speed into a 0.6 b/t launch.
     */
    private static boolean standsOnDeckOf(AbstractVehicle rider, AbstractVehicle carrier) {
        DeckSnapshot deck = carrier.deckSnapshot();
        if (deck.deckCount() == 0 || rider.mainCubeOBB == null) {
            return false;
        }
        OBB hull = rider.mainCubeOBB.obb();
        Vector3d local = DeckFrame.toLocal(deck.inverse(), deck.pivotX(), deck.pivotY(), deck.pivotZ(),
                hull.centerX(), hull.centerY(), hull.centerZ(), new Vector3d());
        double below = hull.extents().length();
        float[] frames = deck.frames();
        boolean[] landing = deck.landing();
        Quaternionf inverse = new Quaternionf();
        Vector3d p = new Vector3d();
        for (int i = 0, count = deck.count(); i < count; i++) {
            if (!landing[i]) {
                continue;
            }
            int f = i * DeckSnapshot.FRAME;
            inverse.set(frames[f + 6], frames[f + 7], frames[f + 8], frames[f + 9]).conjugate()
                    .transform(p.set(local.x - frames[f], local.y - frames[f + 1], local.z - frames[f + 2]));
            float top = frames[f + 4];
            if (Math.abs(p.x) <= frames[f + 3] && Math.abs(p.z) <= frames[f + 5]
                    && p.y >= top - DECK_STAND_REACH && p.y <= top + below + DECK_STAND_REACH) {
                return true;
            }
        }
        return false;
    }

    /** Whether carrier is anywhere under rider's chain of harnesses and decks. Tick thread. */
    private static boolean carriedBy(AbstractVehicle rider, AbstractVehicle carrier) {
        AbstractVehicle at = rider;
        for (int depth = 0; depth < 8 && at != null; depth++) {
            DeckCarrier above = VehicleHarness.carrierOf(at);
            if (above == null) {
                above = at.carrierLink().supportingCarrier();
            }
            if (above == carrier) {
                return true;
            }
            at = above instanceof AbstractVehicle vehicle ? vehicle : null;
        }
        return false;
    }

    public void support(Entity pEntity) {
        // Passenger pose = its vehicle's seat. Pushed here first (client carrier ticking before a parked vehicle's
        // occupant): old pose = depenetrated + carried spot => seated player jitters 0.25-0.4/frame.
        if (pEntity.noPhysics || this.noPhysics || !collision || pEntity.isPassenger()) {
            return;
        }
        // Attached, gripped or not: deck clip + settle own it. Both here => radial 0.2 shove on mtv.y < 0
        // (server-side for players => snap-back) slid a player under the open C-5 clamshell along it.
        DeckAttachment attachment = VehicleParenting.attachmentOf(pEntity);
        if (attachment != null && attachment.vehicle() == this) {
            return;
        }
        boolean carried = false;
        List<OBB> obbs = getOBBs();
        for (int pass = 0; pass < VehicleBody.SUPPORT_PASSES; pass++) {
            boolean resolvedAny = false;
            for (int i = 0, size = obbs.size(); i < size; i++) {
                if (body.supportDepth(obbs.get(i), pEntity.getBoundingBox()) <= 0) {
                    continue;
                }
                Vector3f push = body.supportMtv();
                Vec3 mtv = new Vec3(push.x, push.y, push.z);
                if (mtv.y < 0) {
                    Vec3 direction = pEntity.position().subtract(this.position()).normalize();
                    direction = direction.scale(0.2f);
                    mtv = new Vec3(direction.x, 0, direction.z);
                } else if (mtv.y > 0) {
                    Vec3 movement = pEntity.getDeltaMovement();
                    pEntity.setOnGround(true);
                    pEntity.fallDistance = 0;
                    pEntity.setDeltaMovement(movement.x, Math.max(0, movement.y), movement.z);
                    carried = true;
                }

                pEntity.setPos(pEntity.getX() + mtv.x, pEntity.getY() + mtv.y, pEntity.getZ() + mtv.z);
                resolvedAny = true;
            }
            if (!resolvedAny) {
                break;
            }
        }
        if (carried) {
            Vec3 carry = body.carriedDisplacement(pEntity.position(), this.getDeltaMovement());
            pEntity.setPos(pEntity.getX() + carry.x, pEntity.getY() + carry.y, pEntity.getZ() + carry.z);
        }
    }

    private void supportEntities(List<Entity> candidates) {
        boolean clientSide = this.level().isClientSide();
        for (int i = 0, size = candidates.size(); i < size; i++) {
            Entity entity = candidates.get(i);
            if (entity instanceof AbstractVehicle || entity.isPassengerOfSameVehicle(this)) {
                continue;
            }
            if (clientSide && !(entity instanceof Player)) {
                continue;
            }
            support(entity);
        }
    }


    /**
     * Turns the hull by the given degrees, but only as far as the world allows; rams whatever refuses.
     * @return the rotation actually applied, in degrees
     */
    public float turnBy(float degrees) {
        if (degrees == 0) {
            return 0;
        }
        if (!collision || mainCubeOBB == null) {
            this.setYRot(this.getYRot() + degrees);
            return degrees;
        }
        OBB obb = mainCubeOBB.obb();
        double radius = obb.extents().length();
        double tipSwing = Math.toRadians(Math.abs(degrees)) * radius;
        BoxBuffer turnBoxes = body.turnBoxes();
        turnBoxes.clear();
        AABB bounds = getBoundingBox().inflate(Math.max(1.0, tipSwing + 0.5));
        ChunkCollisionCache cache = ChunkCollisionCache.of(this.level());
        boolean deckNear = carrierLink.active();
        if (!deckNear && !covers(preparedBounds, bounds) && !cache.prepare(this.level(), bounds)) {
            this.setYRot(this.getYRot() + degrees);
            return degrees;
        }
        cache.collectBoxes(bounds, turnBoxes);
        if (turnBoxes.isEmpty() && !deckNear) {
            this.setYRot(this.getYRot() + degrees);
            return degrees;
        }

        AABB rammed = body.turnRam(degrees, getX(), getY(), getZ());
        if (rammed == null) {
            if (deckNear && carrierLink.overlaps(body.turnTrial())) {
                return 0;
            }
            this.setYRot(this.getYRot() + degrees);
            return degrees;
        }
        physicsEngine.ramByRotation(rammed, tipSwing);
        return pivotsWhenBlocked() && turnAboutCorner(degrees, deckNear) ? degrees : 0;
    }

    /** A turn refused about the centre is retried about a hull corner. */
    protected boolean pivotsWhenBlocked() {
        return false;
    }

    /** Tail or nose against a wall: the corner stays, the free end swings out. {@link #turnBy} has gathered the boxes. */
    private boolean turnAboutCorner(float degrees, boolean deckNear) {
        OBB obb = mainCubeOBB.obb();
        double radians = Math.toRadians(-degrees);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        Vector3f arm = new Vector3f();
        for (int corner = 0; corner < 4; corner++) {
            arm.set((corner & 1) == 0 ? obb.extents().x : -obb.extents().x, 0,
                    (corner & 2) == 0 ? -obb.extents().z : obb.extents().z);
            obb.rotation().transform(arm);
            double x = obb.centerX() + arm.x, z = obb.centerZ() + arm.z;
            if (body.turnRam(degrees, x, getY(), z) != null || deckNear && carrierLink.overlaps(body.turnTrial())) {
                continue;
            }
            double dx = getX() - x, dz = getZ() - z;
            setPos(x + dx * cos + dz * sin, getY(), z - dx * sin + dz * cos);
            setYRot(getYRot() + degrees);
            return true;
        }
        return false;
    }

    public CompoundBody collisionBody() {
        return body.pieces();
    }

    public VehicleBody body() {
        return body;
    }

    public VehicleFire fire() {
        return fire;
    }

    @Override
    public HullWear hullWear() {
        return hullWear;
    }

    @Override
    public PlateWear plateWear() {
        return plateWear;
    }

    @Override
    @Nullable
    public HullProfile hullProfile() {
        return armorProfile;
    }

    @Override
    public boolean eraLive(String plateId, int cell) {
        return addonArmor.arrayLive(plateId, cell);
    }

    @Override
    @Nullable
    public OBB mainBox() {
        return mainCubeOBB == null ? null : mainCubeOBB.obb();
    }

    /**
     * The systems this vehicle's collision pieces declare, and what condition they are in.
     *
     * <p>Built on first use rather than on construction, because the pieces come from the pack and a
     * save may be read before they exist.
     */
    public HullComponents hullComponents() {
        if (hullComponents == null) {
            hullComponents = HullComponents.of(this);
            if (level().isClientSide()) {
                hullComponents.fromSync(entityData.get(SYSTEMS));
            } else if (hullComponentSave != null) {
                hullComponents.load(hullComponentSave);
                if (dataInitialized) {
                    hullComponentSave = null; // earlier builds are discarded by initData; keep the save for the real one
                }
            }
        }
        return hullComponents;
    }

    public DeckCarry deckCarry() {
        return deckCarry;
    }

    public CarrierLink carrierLink() {
        return carrierLink;
    }

    @Nullable
    public VehicleHarness harness() {
        return harness;
    }

    public void setHarness(@Nullable VehicleHarness harness) {
        this.harness = harness;
    }

    public int harnessDwell() {
        return harnessDwell;
    }

    /**
     * Whether something solid is under this vehicle, counting a carrier's deck.
     *
     * <p>The block below is the only ground a land vehicle can be on, and at sea there is never one:
     * a plane sitting on a flight deck has air under its wheels and open water under that. Both
     * carrier ids are synced, so this answers the same on a client as on the server, which the block
     * lookup also does but for the wrong reason.
     */
    public boolean groundedOrOnDeck() {
        return level().getBlockState(blockPosition().below()).isSolid()
                || deckCarrierId() >= 0 || harnessCarrierId() >= 0;
    }

    public int deckCarrierId() {
        return entityData.get(DECK_CARRIER);
    }

    public void setDeckCarrierId(int id) {
        if (entityData.get(DECK_CARRIER) != id) {
            entityData.set(DECK_CARRIER, id);
        }
    }

    public Vector3f deckLocal() {
        return entityData.get(DECK_LOCAL);
    }

    public Quaternionf deckLocalRotation() {
        return entityData.get(DECK_LOCAL_ROTATION);
    }

    /** Server: sets only on change (tolerance 1e-4), a parked vehicle sends nothing. */
    public void setDeckLocal(Vector3d local, Quaternionf rotation) {
        Vector3f was = entityData.get(DECK_LOCAL);
        if (Math.abs(was.x - local.x) > 1.0e-4 || Math.abs(was.y - local.y) > 1.0e-4 || Math.abs(was.z - local.z) > 1.0e-4) {
            entityData.set(DECK_LOCAL, new Vector3f((float) local.x, (float) local.y, (float) local.z));
        }
        if (!entityData.get(DECK_LOCAL_ROTATION).equals(rotation, 1.0e-5f)) {
            entityData.set(DECK_LOCAL_ROTATION, new Quaternionf(rotation));
        }
    }

    public int tickRegion() {
        return tickRegion;
    }

    public long lastTickTime() {
        return lastTickTime;
    }

    /** Ticks left of the interpolation toward the pose the server last reported. */
    public int clientLerpSteps() {
        return lerpSteps;
    }

    /** Consumes one of those ticks, for a caller that interpolated the step itself. */
    public void takeClientLerpStep() {
        if (lerpSteps > 0) {
            lerpSteps--;
        }
    }

    /** The rotation the server last reported, which pairs with {@link #lerpTargetX()}. Predicted: own pose. */
    public float lerpTargetXRot() {
        return lerpSteps > 0 && prediction == null ? lerpXRot : getXRot();
    }

    public float lerpTargetYRot() {
        return lerpSteps > 0 && prediction == null ? lerpYRot : getYRot();
    }

    public float lerpTargetZRot() {
        return lerpSteps > 0 && prediction == null ? lerpZRot : getZRot();
    }

    @Override
    public double lerpTargetX() {
        return prediction == null ? super.lerpTargetX() : getX();
    }

    @Override
    public double lerpTargetY() {
        return prediction == null ? super.lerpTargetY() : getY();
    }

    @Override
    public double lerpTargetZ() {
        return prediction == null ? super.lerpTargetZ() : getZ();
    }

    /** Predicted: the server's velocity is ack-old; the snapshot carries it. */
    @Override
    public void lerpMotion(double x, double y, double z) {
        if (prediction == null) {
            super.lerpMotion(x, y, z);
        }
    }

    public void setHarnessDwell(int ticks) {
        this.harnessDwell = ticks;
    }

    /** Aircraft crash by their own rules. */
    private void tickLanding() {
        if (this instanceof FixedWingVehicle || this instanceof RotaryWingVehicle || VehicleHarness.isHarnessed(this)) {
            lastFall = 0;
            return;
        }
        if (!onGround()) {
            lastFall = Math.max(0, -getDeltaMovement().y);
        } else if (lastFall > 0) {
            DamageSystem.landingHurt(this, lastFall);
            lastFall = 0;
        }
    }

    @Nullable
    public CargoHold cargoHold() {
        return cargoHold;
    }

    /** {@code part} may close now (cargo hold, hardpoint door); false => reason shown to {@code player}. Open/off parts: true. */
    public boolean mayClose(SwitchableUnit<?> part, @Nullable Player player) {
        if (crane != null && crane.locks(part)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("vehicle.combinedassault.crane.outriggers_locked"), true);
            }
            return false;
        }
        if (cargoHold != null && !cargoHold.mayClose(part, player)) {
            return false;
        }
        Component refusal = network.refusal(part);
        if (refusal == null) {
            refusal = Hardpoints.doorRefusal(this, part);
        }
        if (refusal != null && player != null) {
            player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
        }
        return refusal == null;
    }

    @Nullable
    public Component openRefusal(SwitchableUnit<?> part) {
        return openRefusal(part, null);
    }

    /** Off door with a {@code closed_with} seat taken by other than {@code leaving} => reason; else null. */
    @Nullable
    public Component openRefusal(SwitchableUnit<?> part, @Nullable Entity leaving) {
        if (part.isOn() || !(part instanceof DoorUnit door) || door.closedWith().isEmpty()) {
            return null;
        }
        for (Seat seat : seats) {
            if (seat.passengerId != -1 && (leaving == null || seat.passengerId != leaving.getId())
                    && door.closedWith().contains(seat.partUnit)) {
                String id = seat.partUnit.getId();
                return Component.translatable("door.combinedassault.seat_taken",
                        Component.translatableWithFallback("part.combinedassault." + id, id));
            }
        }
        return null;
    }

    /** {@link #openRefusal} null; else reason shown to {@code player}. */
    public boolean mayOpen(SwitchableUnit<?> part, @Nullable Player player) {
        Component refusal = openRefusal(part);
        if (refusal != null && player != null) {
            player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
        }
        return refusal == null;
    }

    private void closeFor(Seat seat) {
        for (PartUnit<?> part : partUnits) {
            if (part instanceof DoorUnit door && door.isOn() && door.closedWith().contains(seat.partUnit) && mayClose(door, null)) {
                door.setOn(false);
            }
        }
    }

    /** Hold door, else part {@code cargo_doors} / {@code ramp}; null => none. */
    @Nullable
    public SwitchableUnit<?> cargoDoor() {
        if (cargoHold != null && cargoHold.door() != null) {
            return cargoHold.door();
        }
        for (PartUnit<?> part : getPartUnits()) {
            if (part instanceof SwitchableUnit<?> door
                    && ("cargo_doors".equals(part.getData().getId()) || "ramp".equals(part.getData().getId()))) {
                return door;
            }
        }
        return null;
    }

    public CompoundTag cargoView() {
        return entityData.get(CARGO_VIEW);
    }

    /** Both sides: vehicles stowed in the hold. */
    public boolean carriesStowed() {
        return !cargoView().isEmpty();
    }

    public void setCargoView(CompoundTag view) {
        entityData.set(CARGO_VIEW, view);
    }

    public VehicleParachute parachute() {
        return parachute;
    }

    public boolean parachuteDeployed() {
        return entityData.get(PARACHUTE_DEPLOYED);
    }

    public void setParachuteDeployed(boolean deployed) {
        entityData.set(PARACHUTE_DEPLOYED, deployed);
    }

    public boolean deckSeekBlocked() {
        return deckSeekBlocked;
    }

    /** Airdropped: static line armed, no deck seek. */
    public void setDeckSeekBlocked(boolean blocked) {
        deckSeekBlocked = blocked;
        if (blocked) {
            parachute.armStaticLine();
        }
    }

    /** On a car on the track: saved with it. */
    @Override
    public boolean shouldBeSaved() {
        return !VehicleMounts.keptByRailway(this) && super.shouldBeSaved();
    }

    @Override
    protected boolean borrowsHold() {
        return VehicleHarness.isMounted(this);
    }

    @Override
    @Nullable
    protected ContainerCraft borrowedHold() {
        if (!(VehicleHarness.carrierOf(this) instanceof ContainerCraft carrier)) {
            return null;
        }
        ContainerCraft root = carrier.borrowsHold() ? carrier.borrowedHold() : carrier;
        return root != null && root.hasContainer() ? root : null;
    }

    public List<AbstractVehicle> harnessedVehicles() {
        return harnessedVehicles;
    }

    @Override
    public Vec3 carrierCenterOffset() {
        return centerOffset;
    }

    @Nullable
    public TowLink towLink() {
        return towLink;
    }

    public void setTowLink(@Nullable TowLink link) {
        this.towLink = link;
    }

    @Nullable
    public TowLinks.Pending pendingTow() {
        return pendingTow;
    }

    public void setPendingTow(@Nullable TowLinks.Pending pending) {
        this.pendingTow = pending;
    }

    public int getTowTractorId() {
        return entityData.get(TOW_TRACTOR);
    }

    public void setTowTractorId(int id) {
        if (entityData.get(TOW_TRACTOR) != id) {
            entityData.set(TOW_TRACTOR, id);
        }
    }

    public int getTowHitch() {
        return entityData.get(TOW_HITCH);
    }

    public void setTowHitch(int packed) {
        if (entityData.get(TOW_HITCH) != packed) {
            entityData.set(TOW_HITCH, packed);
        }
    }

    public float getTowCable() {
        return entityData.get(TOW_CABLE);
    }

    public void setTowCable(float blocks) {
        entityData.set(TOW_CABLE, blocks);
    }

    public int harnessCarrierId() {
        return entityData.get(HARNESS_CARRIER);
    }

    public void setHarnessCarrierId(int id) {
        entityData.set(HARNESS_CARRIER, id);
    }

    private static final int OVERSPEED_LOG_INTERVAL = 100;

    private int overspeedLogTick = -OVERSPEED_LOG_INTERVAL;

    /** Caps this tick's movement at what the substep loop can actually slice safely. */
    private Vec3 clampToSweepBudget(Vec3 movement) {
        double length = movement.length();
        if (!VehicleBody.overBudget(length)) {
            return movement;
        }
        if (tickCount - overspeedLogTick >= OVERSPEED_LOG_INTERVAL) {
            overspeedLogTick = tickCount;
            CombinedAssault.LOGGER.warn(
                    "{} #{} asked to move {} blocks in one tick; clamped to {} so collision"
                            + " substeps stay under {} blocks. Velocity is {} — this usually means"
                            + " nothing is cancelling its fall.",
                    getType().toShortString(), getId(), String.format(Locale.ROOT, "%.2f", length),
                    String.format(Locale.ROOT, "%.2f", VehicleBody.MAX_TRAVEL), VehicleBody.SAFE_STEP,
                    getDeltaMovement());
        }
        return VehicleBody.clampTravel(movement);
    }

    public void impact(Entity entity) {
        if (this.equals(entity.getVehicle())) {
            return;
        }
        // A hull does not run over what it is carrying. A rider on a deck is moved kinematically, so its
        // world velocity is zero while the hull's is not, and the closing speed this reads is the whole
        // speed of the ship: on a carrier under way that is instant death for anyone who steps out of a
        // parked aircraft.
        DeckAttachment attachment = VehicleParenting.attachmentOf(entity);
        if (attachment != null && attachment.vehicle() == this && attachment.gripped()) {
            return;
        }
        LivingEntity driver = getDriver();
        if (entity instanceof TamableAnimal tamableAnimal) {
            if (tamableAnimal.getOwner() == driver) {
                return;
            }
        }
        if (entity instanceof AbstractVehicle vehicle) {
            if (vehicle.hurtTick > 0) {
                return;
            }
        }
        double velocity = this.getDeltaMovement().length();
        if (velocity == 0) {
            return;
        }
        if (entity instanceof LivingEntity living) {
            float damage = RunOver.hit(this, living);
            if (damage > 0) {
                entity.hurt(VehicleDamageTypes.Sources.vehicleCollision(level().registryAccess(), this, this.getDriver(), null), damage);
            }
            return;
        }
        double entityVelocity = entity.getDeltaMovement().dot(this.getDeltaMovement()) / velocity;
        double relVelocity = (velocity - entityVelocity) * 10;
        if (relVelocity > 1) {
            entity.hurt(VehicleDamageTypes.Sources.vehicleCollision(level().registryAccess(), this, this.getDriver(), null),
                    (float) (0.5 * (curbWeight / PhysicsHelper.KILOGRAMS_PER_TONNE) * relVelocity * relVelocity));
        }
    }

    public void triggerPosRotUpdate() {
        ClientboundMoveEntityPacket.PosRot packet = new ClientboundMoveEntityPacket.PosRot(this.getId(), (byte) 0, (byte) 0, (byte) 0, (byte) 0, (byte) 0, this.onGround());
        ((ServerLevel) this.level()).getChunkSource().broadcast(this, packet);
    }

    /** Unsprung (emplacement, trailer): climbs nothing; skirt 1 above a 0.35 base plate left its fall unswept. */
    @Override
    public float maxUpStep() {
        return hasSuspension() ? 1.0F : 0.0F;
    }

    @Nullable
    public PhysicsTrace physicsTrace() {
        return physicsTrace;
    }

    public void setPhysicsTrace(@Nullable PhysicsTrace physicsTrace) {
        this.physicsTrace = physicsTrace;
    }

    public void aiStep() {
        applyVelocityDeadband();
        this.level().getProfiler().push("travel");
        long planAt = TrialProfile.start();
        physicsRig.capturePose(this);
        physicsRig.bindWorld(ChunkCollisionCache.of(this.level()));
        planTravel(physicsRig);
        TrialProfile.stop(TrialProfile.Stage.PLAN, planAt);
        TrialProfile.count(TrialProfile.Work.SUBSTEPS, physicsRig.substeps);
        long travelAt = TrialProfile.start();
        body.solve(physicsRig);
        flushTravel(physicsRig);
        TrialProfile.stop(TrialProfile.Stage.TRAVEL, travelAt);
        this.level().getProfiler().pop();

        this.level().getProfiler().push("push");
        {
            long pushAt = TrialProfile.start();
            this.pushEntities();
            TrialProfile.stop(TrialProfile.Stage.PUSH, pushAt);
        }
        this.level().getProfiler().pop();
    }

    private void applyVelocityDeadband() {
        Vec3 v = this.getDeltaMovement();
        double dx = v.x;
        double dy = v.y;
        double dz = v.z;
        if (Math.abs(v.x) < 0.001D) {
            dx = 0.0D;
        }
        if (Math.abs(v.y) < 0.001D) {
            dy = 0.0D;
        }
        if (Math.abs(v.z) < 0.001D) {
            dz = 0.0D;
        }
        this.setDeltaMovement(dx, dy, dz);
    }




    /**
     * Tick thread. Workers never consult providers => a provider with geometry near => sync.
     * Gate on "any provider registered" FORBIDDEN: Create or Sable installed => every vehicle sync.
     */
    @Override
    public boolean steppable() {
        return mainCubeOBB != null;
    }

    @Override
    public BodyState bodyState() {
        return bodyState;
    }

    @Override
    public void capture(BodyState s, boolean async) {
        VehicleCapture.capture(this, s, async);
    }

    @Override
    public HullPiece mainPiece() {
        return mainCubeOBB;
    }

    @Override
    public CompoundBody compound() {
        return collisionBody();
    }

    @Override
    public DeckView deck() {
        return carrierLink;
    }

    @Override
    public void neighbours(AABB bounds, List<PhysicsBody> out) {
        // Heartbeat of a resting hull wakes nobody: parked side by side, each woke the other for 20 ticks, forever.
        if (resting()) {
            return;
        }
        out.addAll(level().getEntitiesOfClass(AbstractVehicle.class, bounds));
    }

    @Override
    public List<? extends PhysicsBody> coupledBehind() {
        return TowLinks.towedBy(this);
    }

    @Override
    public void springs(SpringRows rows, CellTops surface) {
        VehicleCapture.springs(this, rows, surface);
    }

    @Override
    public void hold() {
        physicsRig.capturePose(this);
    }

    public boolean providerNear(AABB gather) {
        List<CollisionProvider> registered = CollisionProviders.PROVIDERS.values();
        if (registered.isEmpty()) {
            return false;
        }
        for (int i = 0, size = registered.size(); i < size; i++) {
            if (registered.get(i).begin(this, gather) != null) {
                return true;
            }
        }
        return false;
    }

    /** Client: prepare sections, decide how finely to slice this tick's predicted movement. */
    private void planTravel(PhysicsRig rig) {
        Vec3 movement = getDeltaMovement();
        boolean moving = movement.lengthSqr() > 1.0e-8;
        if (!collision || !moving) {
            rig.travelMovement = movement;
            rig.swept = false;
            rig.substeps = 1;
            rig.carried = List.of();
            return;
        }
        AABB gather = getBoundingBox().expandTowards(movement).expandTowards(0, maxUpStep(), 0)
                .inflate(SAMPLE_GATE_MARGIN);
        boolean anySolidNear = ChunkCollisionCache.of(this.level()).prepare(this.level(), gather);
        preparedBounds = gather;
        tickAnySolidNearby = anySolidNear;
        boolean deckNear = carrierLink.refresh(this, gather);
        plan(rig, movement, deckNear, anySolidNear);
        rig.carried = rig.substeps > 1
                ? this.level().getEntities(this, getBoundingBox().expandTowards(movement),
                        EntitySelector.pushableBy(this))
                : List.of();
    }

    /** Swept gate, sweep budget, slices. Worker-safe: rig sections only. */
    private void plan(PhysicsRig rig, Vec3 movement, boolean deckNear, boolean anySolidNear) {
        boolean swept = collision && movement.lengthSqr() > 1.0e-8
                && (deckNear || (anySolidNear && ChunkCollisionCache.anyBoxIn(rig.sections,
                        rig.bounds().expandTowards(movement).inflate(1.0))));
        if (swept) {
            movement = clampToSweepBudget(movement);
        }
        body.plan(rig.sections, rig.hull.rotation());
        rig.travelMovement = movement;
        rig.swept = swept;
        rig.substeps = swept ? body.substeps(movement) : 1;
    }





    /**
     * Unregistered (asleep, or not yet ticked) inside a stepping vehicle's reach: joins this tick's step as it stands,
     * awake from the next. Asleep left out => a falling hull met a parked tank only on heartbeat ticks, 1.1 deep.
     */
    @Override
    public boolean wakeForStep() {
        if (this.isRemoved() || mainCubeOBB == null || !collision || pendingMount != null
                || VehicleHarness.isHarnessed(this)) {
            return false;
        }
        // Still train member: joins the step, count kept. Restarted => tractor and trailer woke each other by turns,
        // parked train never slept.
        if (!((towLink() != null || !TowLinks.towedBy(this).isEmpty()) && atRest())) {
            physicsRestTicks = 0;
        }
        Vec3 movement = getDeltaMovement();
        physicsEngine.noteDrive(movement, movement);
        physicsEngine.sampleBuoyancy();
        return true;
    }

    /** Tick thread, before the level's {@link PhysicsStep}: controllers edit velocity and yaw; buoyancy sampled live. */
    private void prepareStep() {
        TreeRam.clear(this);
        applyVelocityDeadband();
        Vec3 before = getDeltaMovement();
        tickMove();
        physicsEngine.noteDrive(before, getDeltaMovement());
        physicsEngine.sampleBuoyancy();
    }

    /** Step capture, tick thread: rig at the captured hull pose, world prepared (pinned unless live), deck frozen. */
    public void bindStepWorld(BodyState step, AABB gather) {
        PhysicsRig rig = physicsRig;
        rig.capturePose(this);
        rig.hull.setCenter(step.hullX, step.hullY, step.hullZ);
        rig.hull.setRotation(step.hullRotation);
        rig.refreshAxes();
        ChunkCollisionCache cache = ChunkCollisionCache.of(this.level());
        if (step.live) {
            tickAnySolidNearby = cache.prepare(this.level(), gather);
            rig.bindWorld(cache);
        } else {
            tickAnySolidNearby = cache.prepareAndPin(this.level(), gather, pinnedSections);
            rig.bindWorld(pinnedSections);
        }
        preparedBounds = gather;
        collisionCursor = rig.cursor;
        step.sections = rig.sections;
        step.cursor = rig.cursor;
        carrierLink.refresh(this, gather);
        Vec3 movement = getDeltaMovement();
        rig.carried = body.substeps(movement) > 1
                ? this.level().getEntities(this, getBoundingBox().expandTowards(movement), EntitySelector.pushableBy(this))
                : List.of();
    }

    /** Gap: providers without boxes are not seen. */
    @Override
    public void providerBoxes(AABB bounds, List<CollisionProvider.Session> sessions, IntArrayList base, OrientedBoxes out) {
        List<CollisionProvider.Session> open = openProviderSessions(bounds);
        for (int i = 0, size = open.size(); i < size; i++) {
            CollisionProvider.Session session = open.get(i);
            base.add(out.size());
            session.collectBoxes(bounds, out);
            sessions.add(session);
        }
    }

    /**
     * Island task: attitude turned by dq about the COM (unswept: speculative contacts bound it), then the COM's
     * displacement through the travel sweep. Velocity loses what the sweep refused.
     */
    @Override
    public void integrate(StepResult r) {
        VehicleCapture.solved(this, bodyState, r);
        integrateStep(bodyState, r.dp, r.dq, r.velocity, r.grounded);
    }

    private void integrateStep(BodyState step, Vector3f dp, Quaternionf dq, Vector3f velocity, boolean grounded) {
        PhysicsRig rig = physicsRig;
        if (dq.x != 0 || dq.y != 0 || dq.z != 0) {
            physicsEngine.setAttitude(rig, new Quaternionf(dq).mul(step.entityRotation));
        }
        physicsEngine.rightInLiquid(rig);
        Quaternionf applied = rig.rotYXZ();
        Vector3f before = step.entityRotation.transform(new Vector3f(step.comLocal));
        Vector3f after = applied.transform(new Vector3f(step.comLocal));
        rig.setPos(rig.x + before.x - after.x, rig.y + before.y - after.y, rig.z + before.z - after.z);
        Vector3f arm = applied.transform(new Vector3f(step.hullLocal));
        rig.hull.setCenter(rig.x + centerOffset.x + arm.x, rig.y + centerOffset.y + arm.y, rig.z + centerOffset.z + arm.z);
        rig.hull.setRotation(applied.mul(step.hullLocalRotation));
        rig.refreshAxes();
        stepStartX = rig.x;
        stepStartY = rig.y;
        stepStartZ = rig.z;
        // Unswept: the solver's contacts are the collision (speculative margin covers the tick); a second sweep
        // geometry refused what the solver resolved (scope doc). Slices only pace carried entities.
        Vec3 movement = new Vec3(dp.x, dp.y, dp.z);
        int slices = body.substeps(movement);
        rig.travelMovement = movement;
        rig.swept = true;
        rig.substeps = slices;
        for (int i = 0; i < slices; i++) {
            rig.move(movement.x / slices, movement.y / slices, movement.z / slices);
        }
        if (Boolean.getBoolean("wflib.physics.debug")) {
            CombinedAssault.LOGGER.info(String.format(Locale.ROOT, "[rigid] body %d dp %s dq %s v %s rot %.2f/%.2f/%.2f",
                    getId(), dp, dq, velocity, rig.getXRot(), rig.getYRot(), rig.getZRot()));
        }
        rig.setDeltaMovement(new Vec3(velocity.x, velocity.y, velocity.z));
        rig.setOnGround(grounded);
    }

    public boolean predicted() {
        return prediction != null;
    }

    /** Class whose controller and carried state {@link #writePrediction} covers. */
    protected boolean predictable() {
        return false;
    }

    /** Client, driver's input this tick: predict when eligible, else server pose lerped. */
    public void predictInput(ControlUnit input) {
        if (!predictionEligible()) {
            dropPrediction();
            return;
        }
        if (prediction == null) {
            prediction = new Prediction<>(this);
        }
        prediction.input(this, input, input.seq);
    }

    private boolean predictionEligible() {
        var local = new PredictionPolicy.Facts(VehicleSettings.current().predictDriving(), predictable(), mainCubeOBB != null,
                isDestroyed() || isRemoved(), VehicleHarness.isHarnessed(this), deckCarrierId() >= 0, carrierLink.active(),
                entityData.get(TOW_TRACTOR) >= 0, entityData.get(TOW_HITCH) >= 0, true, false);
        // World queries only for a vehicle that passes the local rules.
        if (!PredictionPolicy.eligible(local)) {
            return false;
        }
        return PredictionPolicy.eligible(local.withWorld(terrainLoaded(), neighbourInReach()));
    }

    private boolean terrainLoaded() {
        AABB swept = getBoundingBox().expandTowards(getDeltaMovement().scale(PredictionPolicy.TERRAIN_TICKS));
        // ClientLevel.hasChunk == true => ask the chunk source.
        var chunks = level().getChunkSource();
        for (int cx = SectionPos.blockToSectionCoord(swept.minX), maxX = SectionPos.blockToSectionCoord(swept.maxX); cx <= maxX; cx++) {
            for (int cz = SectionPos.blockToSectionCoord(swept.minZ), maxZ = SectionPos.blockToSectionCoord(swept.maxZ); cz <= maxZ; cz++) {
                if (!chunks.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean neighbourInReach() {
        AABB reach = getBoundingBox().inflate(PredictionPolicy.NEIGHBOUR_REACH);
        for (AbstractVehicle other : level().getEntitiesOfClass(AbstractVehicle.class, reach)) {
            if (other != this && other.collision) {
                return true;
            }
        }
        return false;
    }

    /** Back to the server's pose: its last report blended in over the usual 3 ticks. */
    void dropPrediction() {
        if (prediction == null) {
            return;
        }
        prediction = null;
        lerpSteps = 3;
        lerpRotSteps = 3;
    }

    @Override
    @Nullable
    public Prediction<ControlUnit> prediction() {
        return prediction;
    }

    /** Blocks between two reports past which a client jumps there: other coordinates, not a flight. */
    private static final double FAR_MOVE = 512;

    /** Quarter turns given by edges of the ground so far, 0..3. */
    public int edgeQuarter() {
        return edgeQuarter;
    }

    @Override
    @Nullable
    public Entity crossesWith() {
        if (isRailed()) {
            return this;
        }
        if (harness != null) {
            return VehicleHarness.carrierOf(this) instanceof Entity carrier ? carrier : this;
        }
        if (deckCarrierId() >= 0 && level().getEntity(deckCarrierId()) instanceof Entity carrier) {
            return carrier;
        }
        if (towLink != null) {
            return towLink.tractor();
        }
        CraneHook hook = CraneHook.holding(this);
        return hook == null ? null : hook.carrier() != null ? hook.carrier() : this;
    }

    @Override
    public void crossed(Turn turn) {
        edgeQuarter = edgeQuarter + Math.round(turn.yaw() / 90) & 3;
        controlUnit.face(edgeQuarter);
        yRotO += turn.yaw();
        lerpYRot += turn.yaw();
        deltaMovementO = turn.direction(deltaMovementO);
        physicsRestTicks = 0;
        deckCarry.crossed(turn);
        if (harness != null) {
            harness.crossed(turn);
        }
        if (towLink != null) {
            towLink.crossed(turn);
        }
        if (crane != null) {
            crane.crossed(turn);
        }
        remoteRole.crossed(turn);
        partUnits.forEach(part -> part.crossed(turn));
        decorationUnits.values().forEach(part -> part.crossed(turn));
        turnState(turn);
        if (prediction != null) {
            prediction.crossed(this, turn);
        }
        updateOBBs();
        if (level().isClientSide() && LocalVehiclePlayer.instance().vehicle == this) {
            LocalVehiclePlayer.instance().crossed(turn);
        }
    }

    @Override
    public boolean crossesToSpace() {
        return !isRemote();
    }

    @Override
    public List<AbstractVehicle> crossesSpaceWith() {
        if (level().getServer() instanceof ReplayHost) {
            return List.of();
        }
        AbstractVehicle first = this;
        while (VehicleHarness.carrierOf(first) instanceof AbstractVehicle carrier) {
            first = carrier;
        }
        List<AbstractVehicle> all = new ArrayList<>(List.of(first));
        for (int i = 0; i < all.size(); i++) {
            all.addAll(all.get(i).harnessedVehicles());
        }
        return all;
    }

    @Override
    public void turnForSpace(Quaterniondc turn) {
        float[] angles = new float[3];
        DeckFrame.toEulerYXZ(new Quaternionf(turn).mul(rotYXZ()), new Matrix3f(), angles);
        setYRot(angles[0]);
        setXRot(angles[1]);
        setZRot(angles[2]);
        yRotO = yRot;
        xRotO = xRot;
        zRotO = zRot;
        turn.transform(physicsEngine.angularVelocity);
        physicsRestTicks = 0;
    }

    /** What {@link #writePrediction} covers past position, yaw and motion. */
    protected void turnState(Turn turn) {
        Vector3f spin = physicsEngine.angularVelocity;
        spin.set((float) turn.directionX(spin.x, spin.z), spin.y, (float) turn.directionZ(spin.x, spin.z));
        PhysicsStep.turnWarm(this, turn);
    }

    @Override
    public byte[] turnSnapshot(byte[] state, Turn turn) {
        restoreSnapshot(state);
        setPos(turn.point(position()));
        setYRot(getYRot() + turn.yaw());
        setDeltaMovement(turn.direction(getDeltaMovement()));
        turnState(turn);
        return snapshot();
    }

    @Override
    public ControlUnit newInput() {
        return new ControlUnit();
    }

    @Override
    public void copyInput(ControlUnit from, ControlUnit into) {
        into.copyFrom(from);
    }

    @Override
    public void applyInput(ControlUnit input) {
        controlUnit.copyFrom(input);
        controlUnit.face(edgeQuarter);
    }

    @Override
    public void afterReplayStep() {
        updateOBBs();
    }

    @Override
    @Nullable
    public ServerPlayer predictionOperator() {
        return operatorChannel.get() instanceof ServerPlayer player ? player : null;
    }

    @Override
    public int inputSeq() {
        return controlUnit.seq;
    }

    /** Snapshot: what the next step starts from beyond inputs and the world. */
    protected void writePrediction(FriendlyByteBuf buf) {
        buf.writeDouble(getX());
        buf.writeDouble(getY());
        buf.writeDouble(getZ());
        buf.writeFloat(xRot);
        buf.writeFloat(yRot);
        buf.writeFloat(zRot);
        Vec3 velocity = getDeltaMovement();
        buf.writeDouble(velocity.x);
        buf.writeDouble(velocity.y);
        buf.writeDouble(velocity.z);
        buf.writeBoolean(onGround());
        buf.writeFloat(getPower());
        physicsEngine.writePrediction(buf);
        PhysicsStep.writeWarm(this, buf);
    }

    protected void readPrediction(FriendlyByteBuf buf) {
        setPos(buf.readDouble(), buf.readDouble(), buf.readDouble());
        setXRot(buf.readFloat());
        setYRot(buf.readFloat());
        setZRot(buf.readFloat());
        setDeltaMovement(buf.readDouble(), buf.readDouble(), buf.readDouble());
        setOnGround(buf.readBoolean());
        setPower(buf.readFloat());
        physicsEngine.readPrediction(buf);
        PhysicsStep.readWarm(this, buf);
    }

    @Override
    public byte[] snapshot() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer(256));
        writePrediction(buf);
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        return bytes;
    }

    /** Snapshot in place; OBBs reposed (the next capture bounds from them). */
    @Override
    public void restoreSnapshot(byte[] state) {
        readPrediction(new FriendlyByteBuf(Unpooled.wrappedBuffer(state)));
        updateOBBs();
    }

    /** Client tick thread: the server's step for this vehicle alone, minus its side effects. */
    @Override
    public void predictStep() {
        tickPower();
        if (skipRestingSolve()) {
            return;
        }
        prepareStep();
        StepResult step = PhysicsStep.predict(this);
        PhysicsRig rig = physicsRig;
        if (!step.failed) {
            this.setPos(stepStartX, stepStartY, stepStartZ);
            this.setXRot(rig.getXRot());
            this.setYRot(rig.getYRot());
            this.setZRot(rig.getZRot());
            flushTravel(rig);
            this.setDeltaMovement(rig.getDeltaMovement());
            this.setOnGround(rig.onGround());
        }
        physicsEngine.applyPendingBreaks();
    }

    /** Tick thread, id order (carriers first): pose, velocity, damage, breaks, entity pushes, move event, finishTick. */
    @Override
    public void complete(StepResult step) {
        PhysicsRig rig = physicsRig;
        if (!step.failed) {
            this.setPos(stepStartX, stepStartY, stepStartZ);
            this.setXRot(rig.getXRot());
            this.setYRot(rig.getYRot());
            this.setZRot(rig.getZRot());
            flushTravel(rig);
            this.setDeltaMovement(rig.getDeltaMovement());
            this.setOnGround(rig.onGround());
            if (!impactsHurt()) {
                scrapeEnergy = 0;
            } else if (rig.impactVelocityDiff > 0) {
                impacted(rig);
            } else if (step.belly && !physicsEngine.wheelsGrounded() && !level().isClientSide()) {
                scrapeEnergy = CrashCrater.scrape(this, scrapeEnergy, new Vector3f(bodyState.velocity).add(bodyState.acceleration),
                        getDeltaMovement(), rig.impactPos);
            }
            for (int i = 0, size = step.touched.size(); i < size; i++) {
                impact((AbstractVehicle) step.touched.get(i));
            }
        }
        carrierLink.publish();
        physicsEngine.applyPendingBreaks();
        if (step.woken) {
            // finishTick already ran in this tick's entity tick.
            updateOBBs();
            return;
        }
        this.pushEntities();
        postMoveEvent();
        finishTick(physicsTrace, true);
    }

    /** @param impulse N s left in the hull by a round, a blast or a ram, at world point {@code at} */
    public void shoved(Vec3 at, Vec3 impulse) {
    }

    /** Own gun's {@code recoil_impulse}. */
    public void recoiled(Vec3 at, Vec3 impulse) {
        shoved(at, impulse);
    }

    /** 0 .. 1 set for the shot. */
    public float braced() {
        return 1;
    }

    /** Contact losses of a hull slide not yet ploughed ({@link CrashCrater#scrape}), J. */
    private double scrapeEnergy;

    /** Contacts cancelled more than {@link #impactSpeedThreshold}: yielding part, damage, crater. */
    private void impacted(PhysicsRig rig) {
        BodyState step = bodyState;
        Vec3 after = getDeltaMovement();
        Vector3f lost = new Vector3f(step.velocity).add(step.acceleration)
                .sub((float) after.x, (float) after.y, (float) after.z);
        shoved(rig.impactPos, gained(new Vec3(step.velocity), after).scale(physicsEngine.mass * 20));
        float kept = 1;
        // Wreck pool = weapons only: its own crash would discard it on touchdown.
        if (!isDestroyed()) {
            kept = impactYield(rig.impactPos, lost);
            if (kept < 1) {
                setDeltaMovement(after.add(lost.x * (1 - kept), lost.y * (1 - kept), lost.z * (1 - kept)));
                physicsEngine.angularVelocity.sub(step.spin).mul(kept).add(step.spin);
                lost.mul(kept);
            }
            if (kept == 1) {
                DamageSystem.impactHurt(rig.impactVelocityDiff, rig.impactPos, this);
            }
        }
        if (CrashCrater.digs(lost)) {
            // Ploughed through (furrow lip, soft wall): dead stop from 2.5 b/t on a 1-block lip otherwise.
            float through = CrashCrater.dig(this, lost, rig.impactPos);
            setDeltaMovement(getDeltaMovement().add(lost.x * through, lost.y * through, lost.z * through));
            physicsEngine.angularVelocity.sub(step.spin).mul(1 - through).add(step.spin);
            crumple(step, lost);
        }
    }

    /** Horizontal velocity a contact added; its own way merely stopped does not count. */
    private static Vec3 gained(Vec3 before, Vec3 after) {
        Vec3 own = new Vec3(before.x, 0, before.z), gained = new Vec3(after.x, 0, after.z).subtract(own);
        double speed = own.lengthSqr(), along = speed < 1.0e-8 ? 0 : gained.dot(own) / speed;
        return gained.subtract(own.scale(Mth.clamp(along, -1, 0)));
    }

    /** Spin share a crater-speed impact leaves. TODO estimate. */
    private static final float CRUMPLE_SPIN = 0.5f;

    /**
     * Crater-speed impact is plastic: no rebound against the cancelled velocity, no upward speed gained, impact spin
     * cut. Rigid end-strike + second slap threw an A-10 wreck 21 blocks back up (hit 2.2 b/t down, left 1.2 b/t up);
     * tail on a furrow lip (oblique normal) turned a 2.5 b/t slide into 0.76 b/t up, apex 9.
     */
    private void crumple(BodyState step, Vector3f lost) {
        Vector3f into = new Vector3f(lost).normalize();
        Vec3 after = getDeltaMovement();
        double rebound = -(after.x * into.x + after.y * into.y + after.z * into.z);
        if (rebound > 0) {
            after = after.add(into.x * rebound, into.y * rebound, into.z * rebound);
        }
        setDeltaMovement(after.x, Math.min(after.y, Math.max(0, step.velocity.y + step.acceleration.y)), after.z);
        physicsEngine.angularVelocity.sub(step.spin).mul(CRUMPLE_SPIN).add(step.spin);
    }

    /**
     * Tick thread: a struck part that fails passes on only what it took to break it.
     *
     * @param lost velocity the contacts cancelled, b/t, world
     * @return share of the contact response (dv, spin) the hull keeps, 0..1; < 1 => the part took the damage
     */
    protected float impactYield(Vec3 at, Vector3f lost) {
        return 1;
    }

    /** Step applies {@link PhysicsEngine#bodyDrag}: no aerodynamics of its own. */
    public boolean bodyDrag() {
        return false;
    }

    /** Spin kept per airborne tick. */
    public float airSpinRetention() {
        return PhysicsEngine.AIR_SPIN_RETENTION;
    }

    /** Collision piece gone with a lost part (never the main piece). */
    protected boolean pieceShed(VehicleCubeOBB cube) {
        return false;
    }

    /** Tick thread only. */
    void flushTravel(PhysicsRig rig) {
        var moves = rig.substepMoves;
        int steps = moves.size() / 3;
        // A swept slice has already been clipped against the world by the hull's own cast. Handing
        // it to the vanilla mover makes it walk every cell in this entity's bounding box to derive
        // an axis-aligned answer that is both coarser and thrown away, and that box is the world
        // bound of the rotated hull, so the cost grows with the cube of vehicle size.
        boolean resolved = rig.swept;
        for (int step = 0; step < steps; step++) {
            double dx = moves.getDouble(step * 3);
            double dy = moves.getDouble(step * 3 + 1);
            double dz = moves.getDouble(step * 3 + 2);
            if (resolved) {
                this.setPos(this.getX() + dx, this.getY() + dy, this.getZ() + dz);
            } else {
                this.move(MoverType.SELF, new Vec3(dx, dy, dz));
            }
            this.translateOBBs(dx, dy, dz);
            if (step < steps - 1) {
                this.supportEntities(rig.carried);
            }
        }
        if (resolved && steps > 0) {
            // The vanilla mover would have done this; portals, fire and the like still have to see
            // the blocks the vehicle ended up in.
            this.checkInsideBlocks();
        }
    }

    private static final int SUPPORT_PROBE_CELLS = 2;
    /** Blocks; partial-height cells (soul sand, snow, honey) still reach above it. */
    private static final double INSIDE_FLOOR = 1.0 / 16;

    private static final int FLUID_RECHECK_TICKS = 10;

    /** Cells of the last fluid scan, + what it met (null: dry; else the deepest fluid only). */
    private BlockPos fluidMin, fluidMax;
    @Nullable
    private FluidType fluidMet;
    private double fluidMetHeight;

    /**
     * No fluid in any section palette under the box => vanilla's per-cell scan finds none. Same cells, dry or
     * resting: rescanned every {@link #FLUID_RECHECK_TICKS} (fluid placed or flowing in).
     */
    @Override
    public void updateFluidHeightAndDoFluidPushing() {
        AABB box = getBoundingBox();
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        if (tickCount % FLUID_RECHECK_TICKS != 0 && (fluidMet == null || resting()) && min.equals(fluidMin) && max.equals(fluidMax)) {
            if (fluidMet != null) {
                setFluidTypeHeight(fluidMet, fluidMetHeight);
            }
            return;
        }
        scanFluid();
        fluidMin = min;
        fluidMax = max;
        fluidMet = isInFluidType() ? getMaxHeightFluidType() : null;
        fluidMetHeight = fluidMet == null ? 0 : getFluidTypeHeight(fluidMet);
    }

    private void scanFluid() {
        if (SectionScan.maybeAny(level(), getBoundingBox().deflate(0.001), state -> !state.getFluidState().isEmpty())) {
            super.updateFluidHeightAndDoFluidPushing();
        }
    }

    /**
     * = vanilla, minus air cells (entityInside no-op), the per-cell chunk lookup, and the bottom {@link #INSIDE_FLOOR}:
     * resting contact overlap => every footprint column's floor cell scanned each tick.
     */
    @Override
    protected void checkInsideBlocks() {
        AABB box = getBoundingBox();
        BlockPos min = BlockPos.containing(box.minX + 1.0E-7, box.minY + INSIDE_FLOOR, box.minZ + 1.0E-7);
        BlockPos max = BlockPos.containing(box.maxX - 1.0E-7, box.maxY - 1.0E-7, box.maxZ - 1.0E-7);
        if (!level().hasChunksAt(min, max)) {
            return;
        }
        SectionScan.forEachNonAir(level(), min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ(),
                (pos, state) -> {
                    if (!isAlive()) {
                        return false;
                    }
                    state.entityInside(level(), pos, this);
                    onInsideBlock(state);
                    return true;
                });
    }

    /**
     * Divergence: first collidable cell in the column under the centre, <= {@link #SUPPORT_PROBE_CELLS} down.
     * Vanilla: BlockCollisions over the whole footprint (cost = area), and a sprung hull rides ~0.01 above the
     * blocks => its 1e-6 slab finds none, empty every tick.
     */
    @Override
    protected void checkSupportingBlock(boolean onGround, @Nullable Vec3 movement) {
        if (!onGround) {
            mainSupportingBlockPos = Optional.empty();
            return;
        }
        BlockPos.MutableBlockPos pos = BlockPos.containing(getX(), getBoundingBox().minY, getZ()).mutable();
        for (int i = 0; i <= SUPPORT_PROBE_CELLS; i++, pos.move(Direction.DOWN)) {
            BlockState state = level().getBlockState(pos);
            if (!state.is(PhysicsTags.VEHICLE_GHOST)
                    && !state.getCollisionShape(level(), pos, CollisionContext.of(this)).isEmpty()) {
                mainSupportingBlockPos = Optional.of(pos.immutable());
                return;
            }
        }
        mainSupportingBlockPos = Optional.empty();
    }

    public static class Seat {

        public final Integer seatIndex;
        public final PartUnit<?> partUnit;
        public Integer passengerId;

        public Seat(Integer seatIndex, PartUnit<?> partUnit) {
            this.seatIndex = seatIndex;
            this.partUnit = partUnit;
            this.passengerId = -1;
        }

    }

}
