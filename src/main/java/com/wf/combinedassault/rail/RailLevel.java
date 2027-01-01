package com.wf.combinedassault.rail;

import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.rail.car.Boiler;
import com.wf.combinedassault.rail.car.Engine;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.plan.Pillars;
import com.wf.combinedassault.rail.net.TrackCursor;
import com.wf.combinedassault.rail.train.Dispatcher;
import com.wf.combinedassault.rail.train.Train;
import com.wf.combinedassault.rail.train.Trains;
import com.wf.combinedassault.replay.ReplayHost;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.physics.api.PhysicsStep;
import com.wf.wflib.physics.api.RegionHost;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** A dimension's railway. Main thread only; blocks are written on the thread that owns them. */
public final class RailLevel extends SavedData {

    private static final String NAME = "combinedassault_rail";
    /** Track lost with one bed block, either side of it. */
    private static final double GAP = 0.75;
    /** sin of the largest angle between parallel tracks. */
    private static final double ASKEW = 0.03;
    /** A lost bed block within this of the track breaks it. */
    private static final double BED_REACH = RailMap.HALF_WIDTH + 0.75;
    /** A block of a girder from its line. */
    private static final double GIRDER_REACH = 2.2;
    /** Swing of a hanging car: rad/s, damping ratio, degrees it can go to. */
    private static final double SWING = 2, SWING_DAMPING = 0.35, SWING_STOP = 15;
    private static final float LOOSE_HARDNESS = 0.25F;
    private static final double LOOSE_HEIGHT = 0.2;
    private static final double SWITCH_REACH = 5;
    /** Steps a train may be ahead of the regions its cars are in. */
    private static final int LEAD = 2;
    /** Blocks above the track the wire needs. */
    private static final int CLEARANCE = 6;
    /** How far from its track a signal or stop may stand. */
    private static final double POST_REACH = 3.5;
    /** Entity ticking around a car: at its stop, or about to be hit. */
    private static final TicketType<ChunkPos> KEPT = TicketType.create("combinedassault_rail",
            Comparator.comparingLong(ChunkPos::toLong), 60);
    private static final int TICKET_REFRESH = 20;
    private static final double HALF_CAR = 10;
    /** Adhesion of wet rail against dry. */
    private static final double WET = 0.65;

    private final ServerLevel level;
    private final RailMap map;
    private final Trains trains;
    private final Dispatcher dispatcher;
    private final RailPower power;
    private final TrackBuilder builder;
    private final Wreckage wreckage = new Wreckage();
    private final Map<Long, Boolean> shown = new HashMap<>();
    /** Game time of the last look that found a stop powered. */
    private final Map<Long, Long> powered = new HashMap<>();
    private final Map<UUID, Stored> stored = new HashMap<>();
    /** Hanging car -> angle and its rate, rad and rad/s. */
    private final Map<UUID, double[]> swings = new HashMap<>();

    /** A car without an entity: its save, and where it lies when it is on no track. */
    private static final class Stored {
        final CompoundTag tag;
        RailTraffic.Place at;
        final Engine engine;
        /** Null unless a steam locomotive. */
        final Boiler.Away boiler;
        long askedAt = Long.MIN_VALUE / 2;

        Stored(CompoundTag tag, RailTraffic.Place at, Engine engine) {
            this.tag = tag;
            this.at = at;
            this.engine = engine;
            this.boiler = Nbt.contains(tag, "Boiler") ? new Boiler.Away(Nbt.getCompound(tag, "Boiler")) : null;
        }

        /** One tick of its engine; share of full traction. */
        double run(float throttle) {
            if (boiler != null) {
                return boiler.run(throttle);
            }
            float energy = Nbt.getFloat(tag, "Energy");
            float power = energy > 0 ? Math.min(100, Nbt.getFloat(tag, "Power") + 1) : 0;
            tag.putFloat("Power", power);
            tag.putFloat("Energy", Math.max(0, energy - engine.burn() * Engine.share(throttle) * power / 100));
            return power > 20 ? power / 100 : 0;
        }
    }

    private RailLevel(ServerLevel level, RailMap map, Trains trains) {
        this.level = level;
        this.map = map;
        this.trains = trains;
        this.power = new RailPower(map);
        this.builder = new TrackBuilder(this, level);
        this.dispatcher = new Dispatcher(map, trains, this::change, new Dispatcher.Yard() {
            @Override
            public double fill(UUID car) {
                return RailTraffic.of(level).orders.getOrDefault(car, RailTraffic.Order.NONE).fill();
            }

            @Override
            public boolean powered(long post) {
                return RailLevel.this.powered(post);
            }
        });
        map.onCut(trains::edgeCut);
        trains.ground(map::beside);
        trains.buffers(end -> map.buffer(end) != null || map.kind(RailNetwork.edgeOf(end)) == TrackKind.MONORAIL);
    }

    public static RailLevel get(ServerLevel level) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("rail network off the main thread");
        }
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> fresh(level),
                (tag, registries) -> load(level, tag)), NAME);
    }

    public static RailLevel load(ServerLevel level, CompoundTag tag) {
        RailMap map = RailMap.fromBytes(Nbt.getByteArray(tag, "network"));
        RailLevel rail = new RailLevel(level, map, Trains.fromBytes(Nbt.getByteArray(tag, "trains"), map.net()));
        rail.power.load(Nbt.getCompound(tag, "power"));
        rail.dispatcher.read(Nbt.getByteArray(tag, "schedules"));
        rail.builder.load(tag.getList("builds", Tag.TAG_COMPOUND));
        for (Tag each : tag.getList("cars", Tag.TAG_COMPOUND)) {
            CompoundTag car = (CompoundTag) each;
            CompoundTag at = Nbt.contains(car, "at") ? Nbt.getCompound(car, "at") : null;
            rail.stored.put(car.getUUID("id"), new Stored(Nbt.getCompound(car, "entity"), at == null ? null
                    : new RailTraffic.Place(0, Nbt.getDouble(at, "x"), Nbt.getDouble(at, "y"), Nbt.getDouble(at, "z"),
                    Nbt.getFloat(at, "yaw"), Nbt.getFloat(at, "pitch"), 0, 0, 0, 0, 0, 0, 0, 0, false, false, false, 0, 0),
                    new Engine(Nbt.getFloat(car, "burn"), Nbt.getFloat(car, "capacity"), Nbt.getInt(car, "fePerUnit"), Nbt.contains(car, "collector") ? Supply.valueOf(Nbt.getString(car, "collector")) : null)));
        }
        return rail;
    }

    private static RailLevel fresh(ServerLevel level) {
        RailMap map = new RailMap();
        return new RailLevel(level, map, new Trains(map.net()));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByteArray("network", map.toBytes());
        tag.putByteArray("trains", trains.toBytes());
        tag.put("power", power.save());
        tag.putByteArray("schedules", dispatcher.toBytes());
        tag.put("builds", builder.save());
        RailTraffic traffic = RailTraffic.of(level);
        ListTag cars = new ListTag();
        for (Train train : trains.all()) {
            for (Train.Car car : train.cars()) {
                RailCar entity = traffic.live.get(car.id());
                if (entity != null && !entity.isRemoved()) {
                    cars.add(saved(car.id(), new Stored(entity.stow(), null, entity.engine())));
                } else if (stored.containsKey(car.id())) {
                    cars.add(saved(car.id(), stored.get(car.id())));
                }
            }
        }
        stored.forEach((id, s) -> {
            if (trains.of(id) == null) {
                cars.add(saved(id, s));
            }
        });
        tag.put("cars", cars);
        return tag;
    }

    private static CompoundTag saved(UUID id, Stored stored) {
        RailTraffic.Place at = stored.at;
        CompoundTag car = new CompoundTag();
        car.putUUID("id", id);
        car.put("entity", stored.tag);
        car.putFloat("burn", stored.engine.burn());
        car.putFloat("capacity", stored.engine.capacity());
        car.putInt("fePerUnit", stored.engine.fePerUnit());
        if (stored.engine.collector() != null) {
            car.putString("collector", stored.engine.collector().name());
        }
        if (at != null) {
            CompoundTag place = new CompoundTag();
            place.putDouble("x", at.x());
            place.putDouble("y", at.y());
            place.putDouble("z", at.z());
            place.putFloat("yaw", at.yaw());
            place.putFloat("pitch", at.pitch());
            car.put("at", place);
        }
        return car;
    }

    public Trains trains() {
        return trains;
    }

    static void tick(ServerLevel level) {
        if (level.tickRateManager().runsNormally()) {
            get(level).tick(RailTraffic.of(level));
        }
    }

    private void tick(RailTraffic traffic) {
        for (Consumer<RailLevel> work = traffic.inbox.poll(); work != null; work = traffic.inbox.poll()) {
            work.accept(this);
        }
        wreckage.tick(traffic, trains);
        dispatcher.tick();
        power.fill(level);
        if (level.getGameTime() % 5 == 0) {
            lamps();
        }
        if (level.getGameTime() % TICKET_REFRESH == 0) {
            loadStops(traffic);
        }
        if (trains.all().isEmpty() && stored.isEmpty()) {
            traffic.places = Map.of();
            traffic.dragging(wreckage.coupled());
            return;
        }
        setDirty();
        builder.tick(traffic);
        Map<UUID, Double> automatic = new HashMap<>();
        traffic.blocked.keySet().retainAll(traffic.live.keySet());
        trains.blocked((car, front) -> (traffic.blocked(car) & (front ? 1 : 2)) != 0);
        trains.tick(train -> waits(traffic, train) ? null : controls(traffic, train, automatic), level.isRaining() ? WET : 1);
        trains.refused().forEach((id, why) -> {
            for (Train.Car car : trains.of(id) == null ? List.<Train.Car>of() : trains.of(id).cars()) {
                RailCar live = traffic.live.get(car.id());
                if (live != null) {
                    onOwner(level, live.blockPosition(), () -> live.refused(why));
                }
            }
        });
        for (int end : trains.rammed()) {
            if (map.buffer(end) != null) {
                change(RailChange.unmark(map.buffer(end).id()));
            }
        }
        trains.bumps().forEach((id, bump) -> {
            RailCar car = traffic.live.get(id);
            if (car != null) {
                HitRouter.apply(level, car, () -> car.bumped(level, bump));
            }
        });
        wreckage.stepped(trains);
        traffic.automatic.forEach((car, throttle) -> {
            if (trains.of(car) != null && dispatcher.state(trains.of(car)) != null) {
                automatic.putIfAbsent(car, throttle);
            }
        });
        traffic.automatic = Collections.unmodifiableMap(automatic);
        collect(traffic);
        for (UUID car : trains.derailing()) {
            Stored away = stored.get(car);
            if (away != null) {
                away.at = traffic.place(car);
                wreckage.forget(car);
            } else {
                Train train = trains.of(car);
                int i = train.indexOf(car);
                Map<UUID, RailTraffic.Place> from = new HashMap<>();
                places(traffic, train, from);
                traffic.thrown.put(car, thrown(train, i, from.get(car), wreckage.toppled(car), traffic.live.get(car)));
                wreckage.derailed(train, i);
            }
            trains.remove(car);
        }
        swing();
        traffic.atStop = trains.all().stream().filter(train -> dispatcher.state(train) == Dispatcher.State.WAITING)
                .flatMap(train -> train.cars().stream()).map(Train.Car::id).collect(Collectors.toUnmodifiableSet());
        Map<UUID, RailTraffic.Place> places = new HashMap<>();
        for (Train train : trains.all()) {
            places(traffic, train, places);
        }
        traffic.places = Collections.unmodifiableMap(places);
        traffic.dragging(wreckage.coupled());
        traffic.ahead.keySet().removeIf(car -> !places.containsKey(car));
        traffic.live.values().removeIf(car -> car.isRemoved() || !places.containsKey(car.getUUID()));
        for (RailCar car : traffic.live.values()) {
            if (car.leftBehind(level)) {
                away(car.getUUID(), car.stow(), car.engine());
                car.store();
            } else {
                stored.remove(car.getUUID());
            }
        }
        stored.entrySet().removeIf(e -> bringBack(e.getValue(), places.getOrDefault(e.getKey(), e.getValue().at),
                places.containsKey(e.getKey())));
    }

    /** Keeps the turn of the curve; a car that tipped goes over {@code toward}, or outward. */
    private RailTraffic.Throw thrown(Train train, int i, RailTraffic.Place from, Vector3d toward, RailCar car) {
        Consist c = train.consist();
        TrackSample s = new TrackSample();
        train.path().sample(c.position(i), s);
        Vector3d spin = new Vector3d(0, -c.speed(i) * s.curvature / 20, 0);
        boolean hangs = kind(train, i) == TrackKind.MONORAIL;
        if (hangs) {
            toward = null;
        } else if (toward == null && c.tipRatio(i) > 1) {
            toward = new Vector3d(-Math.sin(s.heading), 0, Math.cos(s.heading)).mul(-Math.signum(c.lateral(i)));
        }
        Vector3d velocity = new Vector3d(Math.cos(s.heading), 0, Math.sin(s.heading)).mul(Math.sqrt(1 - s.grade * s.grade))
                .add(0, s.grade, 0).mul(c.speed(i) / 20);
        if (toward != null) {
            double half = car.getMainCubeOBB().obb().extents().x;
            double turn = c.toppling(i, half) / 20;
            // The rail holds it up until it stands on its edge; falling at once, that edge lands first and rights it.
            double high = c.centreHeight(i);
            double ticks = Math.atan2(half, high) / turn;
            double lift = PhysicsEngine.G * ticks / 2 + (Math.hypot(half, high) - high) / ticks;
            spin.add(new Vector3d(0, 1, 0).cross(toward).mul(turn));
            velocity.add(new Vector3d(toward).mul(turn * high)).add(0, lift, 0);
        }
        return new RailTraffic.Throw(from, velocity, spin);
    }

    /** Power from the track to the locomotives on it. */
    private void collect(RailTraffic traffic) {
        Set<UUID> collecting = new HashSet<>();
        for (Train train : trains.all()) {
            for (int i = 0; i < train.cars().size(); i++) {
                UUID car = train.cars().get(i).id();
                Stored away = stored.get(car);
                RailCar entity = traffic.live.get(car);
                Engine engine = away != null ? away.engine : entity != null ? entity.engine() : null;
                if (engine == null || engine.collector() == null) {
                    continue;
                }
                TrackCursor at = train.path().cursor(train.consist().position(i));
                if (!power.live(engine.collector(), at.edge, at.chainage)) {
                    continue;
                }
                collecting.add(car);
                if (away != null) {
                    float energy = Nbt.getFloat(away.tag, "Energy");
                    int room = (int) ((engine.capacity() - energy) * engine.fePerUnit());
                    away.tag.putFloat("Energy", energy + (float) power.draw(engine.collector(), at.edge, at.chainage, room) / engine.fePerUnit());
                } else {
                    int wants = traffic.orders.getOrDefault(car, RailTraffic.Order.NONE).wants() - traffic.granted.getOrDefault(car, 0);
                    int given = wants <= 0 ? 0 : power.draw(engine.collector(), at.edge, at.chainage, wants);
                    if (given > 0) {
                        traffic.granted.merge(car, given, Integer::sum);
                    }
                }
            }
        }
        traffic.collecting = Collections.unmodifiableSet(collecting);
    }

    RailPower power() {
        return power;
    }

    /** Null when done, else why not. */
    public Component electrify(int edge, Supply supply, boolean on) {
        if (on && supply == Supply.OVERHEAD) {
            TrackPath path = map.path(edge);
            TrackSample s = new TrackSample();
            for (double at = 0; at <= path.length(); at++) {
                path.sample(at, s);
                for (int up = 1; up <= CLEARANCE; up++) {
                    BlockPos pos = BlockPos.containing(s.x, s.y + up, s.z);
                    if (!level.isLoaded(pos)) {
                        return Component.translatable("rail.combinedassault.unloaded");
                    }
                    BlockState there = level.getBlockState(pos);
                    if (!there.getCollisionShape(level, pos).isEmpty()) {
                        return Component.translatable("rail.combinedassault.obstructed", there.getBlock().getName(), pos.getX(), pos.getY(), pos.getZ());
                    }
                }
            }
        }
        change(RailChange.supply(edge, supply, on));
        return null;
    }

    /** Counts the step when there is one. */
    private boolean waits(RailTraffic traffic, Train train) {
        for (Train.Car car : train.cars()) {
            RailCar entity = traffic.live.get(car.id());
            if (entity != null && traffic.ahead.getOrDefault(car.id(), 0) >= LEAD && level.isPositionEntityTicking(entity.blockPosition())) {
                return true;
            }
        }
        for (Train.Car car : train.cars()) {
            if (traffic.live.containsKey(car.id())) {
                traffic.ahead.merge(car.id(), 1, Integer::sum);
            }
        }
        return false;
    }

    private Controls controls(RailTraffic traffic, Train train, Map<UUID, Double> running) {
        Controls controls = new Controls();
        controls.trainBrake = 1;
        controls.locoBrake = 1;
        int n = train.cars().size();
        controls.output = new double[n];
        boolean driven = false;
        for (int i = 0; i < n; i++) {
            Train.Car car = train.cars().get(i);
            RailTraffic.Order order = traffic.orders.getOrDefault(car.id(), RailTraffic.Order.NONE);
            controls.output[i] = order.output();
            if (order != RailTraffic.Order.NONE) {
                train.consist().setLoad(i, order.load());
            }
            if (order.driven() && !driven) {
                driven = true;
                controls.lead = i;
                controls.throttle = order.throttle();
                controls.reverser = car.turned() ? -order.reverser() : order.reverser();
                controls.trainBrake = order.trainBrake();
                controls.locoBrake = order.locoBrake();
                controls.sand = order.sand();
            }
        }
        if (driven) {
            dispatcher.suspend(train);
            return controls;
        }
        Controls automatic = builder.drive(traffic, train);
        if (automatic == null) {
            automatic = dispatcher.drive(train);
        }
        if (automatic == null) {
            return controls;
        }
        automatic.output = controls.output;
        for (int i = 0; i < n; i++) {
            UUID car = train.cars().get(i).id();
            running.put(car, automatic.throttle);
            Stored away = stored.get(car);
            if (away != null) {
                automatic.output[i] = away.run((float) automatic.throttle);
            }
        }
        return automatic;
    }

    private boolean powered(long post) {
        BlockPos pos = BlockPos.of(post);
        long now = level.getGameTime();
        if (now % 5 == 0 && level.isPositionEntityTicking(pos)) {
            onOwner(level, pos, () -> {
                if (level.hasNeighborSignal(pos)) {
                    RailTraffic.of(level).ask(rail -> rail.powered.put(post, now));
                }
            });
        }
        return now - powered.getOrDefault(post, now - 100) < 12;
    }

    private void keep(RailTraffic.Place at) {
        keep(new ChunkPos(BlockPos.containing(at.x(), at.y(), at.z())), 0);
    }

    /** {@code around}: chunks to each side that tick too. */
    void keep(ChunkPos chunk, int around) {
        level.getChunkSource().addRegionTicket(KEPT, chunk, 2 + around, chunk, true);
    }

    /** A blast at {@code at} waits: cars there are not back in the world, or the track is not loaded. */
    static boolean awaited(ServerLevel level, Vec3 at, float blast) {
        RailLevel rail = get(level);
        Map<UUID, RailTraffic.Place> places = RailTraffic.of(level).places;
        boolean waits = false;
        for (Map.Entry<UUID, Stored> car : rail.stored.entrySet()) {
            RailTraffic.Place place = places.getOrDefault(car.getKey(), car.getValue().at);
            if (place != null && at.distanceToSqr(place.x(), place.y(), place.z()) < (blast + HALF_CAR) * (blast + HALF_CAR)) {
                rail.keep(place);
                waits = true;
            }
        }
        return waits || !level.isLoaded(BlockPos.containing(at)) && (rail.map.nearest(at.x, at.y, at.z, blast) != null
                || rail.map.nearest(TrackKind.MONORAIL, at.x, at.y, at.z, blast) != null);
    }

    private void loadStops(RailTraffic traffic) {
        for (Train train : trains.all()) {
            if (dispatcher.state(train) == Dispatcher.State.WAITING) {
                for (Train.Car car : train.cars()) {
                    RailTraffic.Place at = traffic.places.get(car.id());
                    if (at != null) {
                        keep(at);
                    }
                }
            }
        }
    }

    private void lamps() {
        boolean all = level.getGameTime() % 100 == 0;
        for (Mark mark : map.marks()) {
            if (!mark.signal()) {
                continue;
            }
            boolean clear = dispatcher.clear(mark);
            Boolean before = shown.put(mark.post(), clear);
            BlockPos pos = BlockPos.of(mark.post());
            if ((all || before == null || before != clear) && level.isPositionEntityTicking(pos)) {
                onOwner(level, pos, () -> {
                    BlockState state = level.getBlockState(pos);
                    if (state.getBlock() instanceof PostBlock && state.getValue(PostBlock.CLEAR) != clear) {
                        level.setBlock(pos, state.setValue(PostBlock.CLEAR, clear), Block.UPDATE_CLIENTS);
                    }
                });
            }
        }
    }

    public TrackBuilder builder() {
        return builder;
    }

    public Dispatcher dispatcher() {
        return dispatcher;
    }

    private static final int MOST_AT_STOP = 8;

    /** Sets up the signal or stop at {@code pos}, in place of the one there; false when no track is near. */
    boolean post(BlockPos pos, Mark.Kind kind, String name) {
        Vec3 at = Vec3.atBottomCenterOf(pos);
        RailMap.Hit rails = find(TrackKind.RAILS, at, POST_REACH);
        RailMap.Hit hit = rails != null ? rails : find(TrackKind.MONORAIL, at, POST_REACH);
        if (hit == null) {
            return false;
        }
        Mark old = markAt(pos);
        unpost(pos);
        TrackSample s = new TrackSample();
        map.path(hit.edge()).sample(hit.chainage(), s);
        boolean onRight = (at.z - s.z) * Math.cos(s.heading) - (at.x - s.x) * Math.sin(s.heading) > 0;
        change(RailChange.mark(new Mark(0, kind, hit.edge(), hit.chainage(), onRight, name, pos.asLong(),
                old == null ? 0 : old.limit())));
        return true;
    }

    /** One train more at the stop, or any number again after {@link #MOST_AT_STOP}. */
    void stepLimit(BlockPos pos) {
        Mark mark = markAt(pos);
        if (mark != null) {
            change(RailChange.unmark(mark.id()));
            change(RailChange.mark(mark.withLimit((mark.limit() + 1) % (MOST_AT_STOP + 1))));
        }
    }

    /** Buffer stop at the end of track within {@code reach}: up, or down again. */
    public BufferItem.Click buffer(Vec3 at, double reach) {
        int end = map.openEnd(at.x, at.y, at.z, reach);
        if (end == -1) {
            return new BufferItem.Click(Component.translatable("rail.combinedassault.no_end"), 0);
        }
        Mark old = map.buffer(end);
        if (old != null) {
            change(RailChange.unmark(old.id()));
            return new BufferItem.Click(Component.translatable("rail.combinedassault.buffer_down"), -1);
        }
        Pose pose = map.leaving(end);
        boolean ground = false;
        for (double along = 0.4; along < BufferItem.LENGTH; along += 0.5) {
            for (int side = -1; side <= 1; side++) {
                double x = pose.x() + Math.cos(pose.heading()) * along - Math.sin(pose.heading()) * side;
                double z = pose.z() + Math.sin(pose.heading()) * along + Math.cos(pose.heading()) * side;
                BlockPos foot = BlockPos.containing(x, pose.y() - 0.01, z);
                if (!level.isLoaded(foot)) {
                    return new BufferItem.Click(Component.translatable("rail.combinedassault.unloaded"), 0);
                }
                for (double up : new double[] {0.5, 1.3}) {
                    BlockPos pos = BlockPos.containing(x, pose.y() + up, z);
                    BlockState there = level.getBlockState(pos);
                    boolean ownBed = along < 1.5 && there.is(RailContent.TRACK);
                    if (!pos.equals(foot) && !ownBed && !there.getCollisionShape(level, pos).isEmpty()) {
                        return new BufferItem.Click(Component.translatable("rail.combinedassault.obstructed", there.getBlock().getName(),
                                pos.getX(), pos.getY(), pos.getZ()), 0);
                    }
                }
                for (BlockPos under : new BlockPos[] {foot, foot.below()}) {
                    BlockState there = level.getBlockState(under);
                    ground |= !there.is(RailContent.TRACK) && !there.getCollisionShape(level, under).isEmpty();
                }
            }
        }
        if (!ground) {
            return new BufferItem.Click(Component.translatable("rail.combinedassault.no_ground"), 0);
        }
        change(RailChange.mark(Mark.buffer(end, RailNetwork.atTo(end) ? map.path(RailNetwork.edgeOf(end)).length() : 0)));
        return new BufferItem.Click(Component.translatable("rail.combinedassault.buffer_up"), 1);
    }

    void unpost(BlockPos pos) {
        Mark mark = markAt(pos);
        if (mark != null) {
            shown.remove(mark.post());
            powered.remove(mark.post());
            power.forget(mark.post());
            change(RailChange.unmark(mark.id()));
        }
    }

    Mark markAt(BlockPos pos) {
        return map.marks().stream().filter(m -> m.post() == pos.asLong()).findFirst().orElse(null);
    }

    private TrackKind kind(Train train, int i) {
        return map.kind(train.path().cursor(train.consist().position(i)).edge);
    }

    /** Hanging cars follow the side pull as damped pendulums. */
    private void swing() {
        Set<UUID> hanging = new HashSet<>();
        for (Train train : trains.all()) {
            for (int i = 0; i < train.cars().size(); i++) {
                if (kind(train, i) == TrackKind.MONORAIL) {
                    UUID car = train.cars().get(i).id();
                    hanging.add(car);
                    double[] now = swings.computeIfAbsent(car, id -> new double[2]);
                    double toward = Math.atan2(train.consist().lateral(i), PhysicsEngine.G * 400);
                    now[1] += (SWING * SWING * (toward - now[0]) - 2 * SWING_DAMPING * SWING * now[1]) / 20;
                    double stop = Math.toRadians(SWING_STOP);
                    double next = Math.clamp(now[0] + now[1] / 20, -stop, stop);
                    now[1] = Math.abs(next) == stop ? 0 : now[1];
                    now[0] = next;
                }
            }
        }
        swings.keySet().retainAll(hanging);
    }

    private static float turned(TrackSample bogie, double x, double z) {
        return (float) Math.toDegrees(Math.IEEEremainder(bogie.heading - Math.atan2(z, x), 2 * Math.PI));
    }

    private static void aside(TrackSample s, double by) {
        s.x -= Math.sin(s.heading) * by;
        s.z += Math.cos(s.heading) * by;
    }

    private void places(RailTraffic traffic, Train train, Map<UUID, RailTraffic.Place> out) {
        Consist c = train.consist();
        List<Train.Car> cars = train.cars();
        boolean driven = cars.stream().anyMatch(car -> traffic.orders.getOrDefault(car.id(), RailTraffic.Order.NONE).driven());
        double permitted = driven ? trains.permitted(train) : Double.POSITIVE_INFINITY;
        TrackSample front = new TrackSample();
        TrackSample rear = new TrackSample();
        for (int i = 0; i < cars.size(); i++) {
            Train.Car car = cars.get(i);
            TrackKind kind = kind(train, i);
            double reach = car.bogies();
            train.path().sample(c.position(i) + reach, front);
            train.path().sample(c.position(i) - reach, rear);
            aside(front, car.middle());
            aside(rear, car.middle());
            double sign = car.turned() ? -1 : 1;
            double dx = (front.x - rear.x) * sign;
            double dy = (front.y - rear.y) * sign;
            double dz = (front.z - rear.z) * sign;
            double span = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double speed = c.speed(i) * sign;
            double roll = kind == TrackKind.RAILS ? (front.cant + rear.cant) / 2 : swings.getOrDefault(car.id(), new double[2])[0];
            float ahead0 = turned(front, front.x - rear.x, front.z - rear.z);
            float behind0 = turned(rear, front.x - rear.x, front.z - rear.z);
            double step = speed / 20 / span;
            boolean ahead = i > 0;
            boolean behind = i + 1 < cars.size();
            out.put(car.id(), new RailTraffic.Place(level.getGameTime(), (front.x + rear.x) / 2, (front.y + rear.y) / 2 + kind.railTop, (front.z + rear.z) / 2,
                    (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.asin(dy / span)),
                    (float) Math.toDegrees(roll * sign), dx * step, dy * step, dz * step, speed, c.lateral(i) * sign, permitted,
                    c.brakePressure(i), car.turned() ? behind : ahead, car.turned() ? ahead : behind,
                    wired(train, c.position(i) + reach) || wired(train, c.position(i) - reach),
                    car.turned() ? behind0 : ahead0, car.turned() ? ahead0 : behind0));
        }
    }

    private boolean wired(Train train, double at) {
        return map.supplied(train.path().cursor(at).edge, Supply.OVERHEAD);
    }

    /** True when there is nothing left to bring back. */
    private boolean bringBack(Stored car, RailTraffic.Place at, boolean railed) {
        BlockPos pos = BlockPos.containing(at.x(), at.y(), at.z());
        if (!level.isPositionEntityTicking(pos) || level.getGameTime() - car.askedAt < 20) {
            return false;
        }
        car.askedAt = level.getGameTime();
        onOwner(level, pos, () -> {
            Entity entity = EntityType.loadEntityRecursive(car.tag, level, e -> e);
            if (entity != null) {
                entity.moveTo(at.x(), at.y(), at.z(), at.yaw(), at.pitch());
                entity.setDeltaMovement(at.vx(), at.vy(), at.vz());
                level.tryAddFreshEntityWithPassengers(entity);
            }
        });
        return !railed;
    }

    /** Onto the track within {@code reach} of {@code at}; false when there is none or it has no room. */
    public boolean board(RailCar car, double load, Vec3 at, double heading, double reach) {
        TrackCursor on = on(car.kind(), at, heading, reach);
        return on != null && trains.of(car.getUUID()) == null && trains.place(car.getUUID(), car.spec(), load, on) != null;
    }

    /** A girder counts from anywhere below it. */
    @Nullable
    private RailMap.Hit find(TrackKind kind, Vec3 at, double reach) {
        return kind == TrackKind.RAILS ? map.nearest(at.x, at.y, at.z, reach) : map.overhead(at.x, at.y, at.z, reach);
    }

    @Nullable
    private TrackCursor on(TrackKind kind, Vec3 at, double heading, double reach) {
        RailMap.Hit hit = find(kind, at, reach);
        if (hit == null) {
            return null;
        }
        TrackSample s = new TrackSample();
        map.path(hit.edge()).sample(hit.chainage(), s);
        return new TrackCursor(hit.edge(), hit.chainage(), Math.cos(s.heading - heading) >= 0);
    }

    /** From the track at {@code at} to a parallel one near {@code to}; null unless a car like this has room there. */
    @Nullable
    public Vec3 across(CarSpec spec, Vec3 at, Vec3 to, double heading, double reach) {
        TrackCursor from = on(TrackKind.RAILS, at, heading, reach), on = on(TrackKind.RAILS, to, heading, reach);
        if (from == null || on == null) {
            return null;
        }
        TrackSample a = new TrackSample(), b = new TrackSample();
        map.path(from.edge).sample(from.chainage, a);
        map.path(on.edge).sample(on.chainage, b);
        return !trains.room(spec, on) || Math.abs(Math.sin(a.heading - b.heading)) > ASKEW ? null : new Vec3(b.x - a.x, b.y - a.y, b.z - a.z);
    }

    /** Off the track without a blow; false unless it stands there by itself. */
    public boolean lift(UUID car) {
        Train train = trains.of(car);
        if (train == null || train.cars().size() != 1 || train.consist().speed(0) != 0) {
            return false;
        }
        dispatcher.schedule(car, null);
        trains.remove(car);
        return true;
    }

    /** Its entity went with its chunk. */
    public void away(UUID car, CompoundTag tag, Engine engine) {
        stored.put(car, new Stored(tag, null, engine));
    }

    public void lost(UUID car) {
        dispatcher.schedule(car, null);
        trains.remove(car);
        stored.remove(car);
        wreckage.forget(car);
        RailTraffic traffic = RailTraffic.of(level);
        traffic.orders.remove(car);
        traffic.thrown.remove(car);
        traffic.live.remove(car);
        traffic.granted.remove(car);
    }

    public void uncouple(UUID car, boolean front) {
        wreckage.uncouple(car, front);
        Train train = trains.of(car);
        if (train == null) {
            return;
        }
        int i = train.indexOf(car);
        int gap = front == train.cars().get(i).turned() ? i : i - 1;
        if (gap >= 0 && gap + 1 < train.cars().size()) {
            trains.split(train, gap);
        }
    }

    /** What the switch at {@code at} is set to now; null when there is none. */
    public Component throwSwitch(Vec3 at) {
        int node = map.switchNear(at.x, at.y, at.z, SWITCH_REACH);
        if (node == -1) {
            return null;
        }
        change(RailChange.throwSwitch(node));
        RailSounds.at(level, at, RailSounds.SWITCH);
        double turn = map.switchTurn(node);
        return Component.translatable("rail.combinedassault.switch_" + (Math.abs(turn) < RailMap.STRAIGHT ? "straight" : turn > 0 ? "right" : "left"));
    }

    public RailMap map() {
        return map;
    }

    /** Lays a piece and its bed; null on success, else why not. */
    public MutableComponent lay(TrackPath path) {
        return lay(TrackKind.RAILS, path);
    }

    public MutableComponent lay(TrackKind kind, TrackPath path) {
        List<RailMap.Bed> bed = RailMap.bed(kind, path);
        MutableComponent refusal = refusal(level, map, kind, path, bed);
        if (refusal != null) {
            return refusal;
        }
        change(RailChange.lay(kind, path));
        place(kind, bed);
        TrackSample end = new TrackSample();
        path.sample(path.length(), end);
        if (kind == TrackKind.MONORAIL) {
            pillars(map.nearest(kind, end.x, end.y, end.z, GAP).edge(), path);
        }
        RailSounds.at(level, new Vec3(end.x, end.y, end.z), RailSounds.LAY);
        return null;
    }

    /** All or none. */
    public Component lay(TrackKind kind, List<TrackPath> paths) {
        for (TrackPath path : paths) {
            Component refusal = refusal(level, map, kind, path, RailMap.bed(kind, path));
            if (refusal != null) {
                return refusal;
            }
        }
        for (TrackPath path : paths) {
            Component refusal = lay(kind, path);
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private void pillars(int edge, TrackPath path) {
        for (Pillars.Pillar pillar : Pillars.under(path, pos -> level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP),
                pos -> level.isLoaded(pos) && level.getBlockState(pos).canBeReplaced())) {
            BlockPos top = pillar.top();
            change(RailChange.mark(new Mark(0, Mark.Kind.PILLAR, edge, pillar.at(), true, "", top.asLong(), pillar.blocks())));
            onOwner(level, top, () -> {
                for (int up = 1 - pillar.blocks(); up <= 0; up++) {
                    level.setBlock(top.above(up), RailContent.PILLAR.get().defaultBlockState().setValue(PillarBlock.TOP, up == 0), Block.UPDATE_ALL);
                }
            });
        }
    }

    /** Null when the piece can be laid. Either side. */
    public static MutableComponent refusal(Level level, RailMap map, TrackKind kind, TrackPath path, List<RailMap.Bed> bed) {
        RailMap.Refusal refusal = map.check(kind, path);
        if (refusal != null) {
            return Component.translatable("rail.combinedassault." + refusal.name().toLowerCase(Locale.ROOT), Math.round(kind.maxGrade * 100));
        }
        for (RailMap.Bed b : bed) {
            BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
            if (!level.isLoaded(pos)) {
                return Component.translatable("rail.combinedassault.unloaded");
            }
            BlockState there = level.getBlockState(pos);
            if (!there.is(RailContent.block(kind)) && !(there.getFluidState().isEmpty() && (there.canBeReplaced() || loose(level, pos, there)))) {
                return Component.translatable("rail.combinedassault.obstructed", there.getBlock().getName(), b.x(), b.y(), b.z());
            }
        }
        return null;
    }

    /** Flowers, saplings, ore indicator rocks: laying clears them. */
    private static boolean loose(Level level, BlockPos pos, BlockState state) {
        float hardness = state.getDestroySpeed(level, pos);
        return !state.hasBlockEntity() && hardness >= 0 && hardness <= LOOSE_HARDNESS
                && state.getCollisionShape(level, pos).max(Direction.Axis.Y) <= LOOSE_HEIGHT;
    }

    /** The only way the network changes: clients replay the same change. */
    private void change(RailChange change) {
        change.apply(map);
        setDirty();
        PacketDistributor.sendToPlayersInDimension(level, new RailMessage(change));
    }

    /** False while a train stands on it. */
    public boolean remove(int edge) {
        if (trains.holds(edge)) {
            return false;
        }
        change(RailChange.remove(edge));
        return true;
    }

    /** {@code items}: handed back. */
    public record TakenUp(Component message, Map<Item, Integer> items) {
    }

    /** Main thread. The whole piece at {@code at}, with its bed, wire, buffer stops and posts. */
    public TakenUp takeUp(Vec3 at, double reach) {
        return takeUp(TrackKind.RAILS, at, reach);
    }

    public TakenUp takeUp(TrackKind kind, Vec3 at, double reach) {
        RailMap.Hit hit = find(kind, at, reach);
        if (hit == null) {
            return new TakenUp(Component.translatable("rail.combinedassault.no_track"), Map.of());
        }
        int edge = hit.edge();
        TrackPath path = map.path(edge);
        List<RailMap.Bed> bed = RailMap.bed(kind, path);
        if (bed.stream().anyMatch(b -> !level.isLoaded(new BlockPos(b.x(), b.y(), b.z())))) {
            return new TakenUp(Component.translatable("rail.combinedassault.unloaded"), Map.of());
        }
        Map<Item, Integer> items = new HashMap<>();
        int pieces = Price.refund(path.length());
        items.put(RailContent.item(kind), pieces);
        if (map.supplied(edge, Supply.OVERHEAD)) {
            items.put(RailContent.OVERHEAD_WIRE.get(), pieces);
        }
        if (kind == TrackKind.RAILS && map.supplied(edge, Supply.THIRD_RAIL)) {
            items.put(RailContent.THIRD_RAIL.get(), pieces);
        }
        List<BlockPos> posts = new ArrayList<>();
        for (Mark mark : map.marks()) {
            if (mark.edge() == edge) {
                if (mark.kind() == Mark.Kind.BUFFER) {
                    items.merge(RailContent.BUFFER_STOP.get(), 1, Integer::sum);
                } else {
                    posts.add(BlockPos.of(mark.post()));
                }
            }
        }
        if (!remove(edge)) {
            return new TakenUp(Component.translatable("rail.combinedassault.blocked"), Map.of());
        }
        for (BlockPos post : posts) {
            onOwner(level, post, () -> level.destroyBlock(post, true));
        }
        Set<RailMap.Bed> kept = kind == TrackKind.RAILS ? Set.of() : joined(path);
        for (RailMap.Bed b : bed) {
            if (kind == TrackKind.RAILS ? map.nearest(b.x() + 0.5, b.y() + (b.layer() - 0.5) / 8, b.z() + 0.5, BED_REACH) == null : !kept.contains(b)) {
                BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
                onOwner(level, pos, () -> {
                    if (level.getBlockState(pos).is(RailContent.block(kind))) {
                        level.removeBlock(pos, false);
                    }
                });
            }
        }
        return new TakenUp(Component.translatable("rail.combinedassault.taken_up", Math.round(path.length())), items);
    }

    /** Blocks of the girders that go on from the ends of {@code path}. */
    private Set<RailMap.Bed> joined(TrackPath path) {
        Set<RailMap.Bed> out = new HashSet<>();
        TrackSample s = new TrackSample();
        for (double at : new double[] {0, path.length()}) {
            path.sample(at, s);
            RailMap.Hit next = map.nearest(TrackKind.MONORAIL, s.x, s.y, s.z, GAP);
            if (next != null) {
                out.addAll(RailMap.bed(TrackKind.MONORAIL, map.path(next.edge())));
            }
        }
        return out;
    }

    static void sendAll(ServerPlayer player) {
        if (player.server instanceof ReplayHost) {
            return;
        }
        player.server.execute(() -> PacketDistributor.sendToPlayer(player,
                new RailMessage(RailChange.all(get(player.serverLevel()).map))));
    }

    /** On the thread that may touch blocks and entities at {@code pos}. */
    public static void onOwner(ServerLevel level, BlockPos pos, Runnable work) {
        RegionHost regions = PhysicsStep.regionHost();
        if (regions == null) {
            work.run();
        } else {
            regions.runOnOwner(level, pos, work);
        }
    }

    private void place(TrackKind kind, List<RailMap.Bed> bed) {
        Map<Long, List<RailMap.Bed>> chunks = new HashMap<>();
        for (RailMap.Bed b : bed) {
            chunks.computeIfAbsent(SectionPos.asLong(b.x() >> 4, 0, b.z() >> 4), c -> new ArrayList<>()).add(b);
        }
        chunks.forEach((chunk, blocks) -> {
            RailMap.Bed first = blocks.getFirst();
            onOwner(level, new BlockPos(first.x(), first.y(), first.z()), () -> {
                for (RailMap.Bed b : blocks) {
                    BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
                    BlockState there = level.getBlockState(pos);
                    if (!there.is(RailContent.block(kind)) && !there.canBeReplaced()) {
                        level.destroyBlock(pos, true);
                    }
                    if (kind == TrackKind.MONORAIL) {
                        level.setBlock(pos, RailContent.GIRDER.get().defaultBlockState(), Block.UPDATE_ALL);
                        continue;
                    }
                    int layers = there.is(RailContent.TRACK) ? Math.max(b.layer(), there.getValue(TrackBlock.LAYERS)) : b.layer();
                    level.setBlock(pos, RailContent.TRACK.get().defaultBlockState().setValue(TrackBlock.LAYERS, layers),
                            Block.UPDATE_ALL);
                }
            });
        });
    }

    void bedLost(BlockPos pos, int layers) {
        RailMap.Hit hit = map.nearest(pos.getX() + 0.5, pos.getY() + (layers - 0.5) / 8, pos.getZ() + 0.5, BED_REACH);
        if (hit != null) {
            change(RailChange.damage(hit.edge(), Math.max(0, hit.chainage() - GAP),
                    Math.min(map.path(hit.edge()).length(), hit.chainage() + GAP)));
        }
    }

    /** The girder is cut through there. */
    void girderLost(BlockPos pos) {
        RailMap.Hit hit = map.nearest(TrackKind.MONORAIL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, GIRDER_REACH);
        if (hit == null || map.net().broken(hit.edge(), hit.chainage())) {
            return;
        }
        List<RailMap.Bed> bed = RailMap.bed(TrackKind.MONORAIL, map.path(hit.edge()));
        // Not when the girder before it was taken down.
        if (bed.stream().noneMatch(b -> b.x() == pos.getX() && b.y() == pos.getY() && b.z() == pos.getZ())) {
            return;
        }
        double from = Math.max(0, hit.chainage() - GAP), to = Math.min(map.path(hit.edge()).length(), hit.chainage() + GAP);
        change(RailChange.damage(hit.edge(), from, to));
        for (RailMap.Bed b : bed) {
            RailMap.Hit at = Math.abs(b.x() - pos.getX()) > 3 || Math.abs(b.z() - pos.getZ()) > 3 ? null
                    : map.nearest(TrackKind.MONORAIL, b.x() + 0.5, b.y() + 0.5, b.z() + 0.5, GIRDER_REACH);
            if (at != null && at.edge() == hit.edge() && at.chainage() >= from && at.chainage() <= to) {
                BlockPos gone = new BlockPos(b.x(), b.y(), b.z());
                onOwner(level, gone, () -> level.removeBlock(gone, false));
            }
        }
    }

    /** Closes the broken stretch within {@code reach}; false when there is none. */
    public boolean repair(TrackKind kind, double x, double y, double z, double reach) {
        RailMap.Hit hit = map.nearest(kind, x, y, z, reach);
        if (hit == null) {
            return false;
        }
        TrackPath path = map.path(hit.edge());
        double from = Math.max(0, hit.chainage() - reach);
        double to = Math.min(path.length(), hit.chainage() + reach);
        boolean broken = false;
        for (double s = from; s < to; s += GAP) {
            broken |= map.net().broken(hit.edge(), s);
        }
        if (!broken) {
            return false;
        }
        change(RailChange.repair(hit.edge(), from, to));
        TrackSample at = new TrackSample();
        path.sample(hit.chainage(), at);
        double range = reach + RailMap.HALF_WIDTH + 1;
        place(kind, RailMap.bed(kind, path).stream().filter(b -> Math.hypot(b.x() + 0.5 - at.x, b.z() + 0.5 - at.z) <= range).toList());
        return true;
    }
}
