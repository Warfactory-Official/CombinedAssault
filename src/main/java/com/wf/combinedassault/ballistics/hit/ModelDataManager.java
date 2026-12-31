package com.wf.combinedassault.ballistics.hit;

import com.google.common.collect.ImmutableMap;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.vehicle.hands.RiderHand;
import com.wf.combinedassault.vehicle.light.VehicleLight;
import com.wf.combinedassault.vehicle.sightline.ViewHide;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.packs.api.PackHosts;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.wf.wflib.platform.ids.Ids;

/**
 * {@link ModelData} per vehicle def from its {@code model} glTF (pack files, both sides). {@code "hitbox": false} =>
 * no hit mesh. Part {@code mounts} grafted under their node first; a grafted part-target socket without an interface
 * targets the carrier part.
 */
public final class ModelDataManager {

    private static final Set<String> HIT_KEYS = Set.of("system", "side", "unit", "spin", "health", "rha", "swept", "skip",
            "index", "road_wheel");
    /** Frame-only: fill the part's {@code rot_info} ({@link MountDefaults}). */
    private static final Set<String> FRAME_KEYS = Set.of("x_rot_min", "x_rot_max", "y_rot_min", "y_rot_max", "follows_clips");
    /** A rotor disc thinner than this is padded to it: a shot must be able to find it. */
    private static final float DISC_THICKNESS = 0.3f;
    /** Disc height from vertices past this share of the radius: blades, not mast, hub or mast radar. */
    private static final float BLADE_SPAN = 0.5f;
    /** Material token {@code armor:<id>}; Blender's {@code .001} duplicate suffix ignored. */
    private static final Pattern PLATE = Pattern.compile("(?:^|[\\s_.])armor:([A-Za-z0-9_]+)(?:\\.\\d+)?$");
    /** Material token: drawn only, never hit (gen_hulls.py: never collides). */
    private static final Pattern DECOR = Pattern.compile("(?i)(?:^|[_ .])decor(?:$|[_ .])");
    private static final Set<NodeRole> PART_TARGET = EnumSet.of(NodeRole.SEAT, NodeRole.DISMOUNT, NodeRole.VIEW,
            NodeRole.SIGHT, NodeRole.SIGHT_LENS, NodeRole.BOLT, NodeRole.EJECT, NodeRole.HAND, NodeRole.FOOT, NodeRole.BELT);

    private ModelDataManager() {
    }

    /** Throws on a broken model, naming it: a vehicle without a rig cannot exist. */
    public static Map<ResourceLocation, ModelData> build(Map<ResourceLocation, JsonObject> vehicles) {
        long start = System.nanoTime();
        ImmutableMap.Builder<ResourceLocation, ModelData> built = ImmutableMap.builder();
        int triangles = 0;
        int mounts = 0;
        List<ModelData> models = vehicles.entrySet().parallelStream().map(entry -> {
            try {
                return build(entry.getKey(), entry.getValue());
            } catch (IOException | RuntimeException e) {
                throw new IllegalStateException(entry.getKey() + ": " + e.getMessage(), e);
            }
        }).toList();
        int at = 0;
        for (ResourceLocation id : vehicles.keySet()) {
            ModelData data = models.get(at++);
            built.put(id, data);
            mounts += data.mounts().mounts().size();
            if (data.hits() != null) {
                for (HitMesh.Node node : data.hits().nodes()) {
                    triangles += node.mesh() == null ? 0 : node.mesh().triangleCount();
                }
            }
        }
        Map<ResourceLocation, ModelData> out = built.build();
        CombinedAssault.LOGGER.info("Vehicle models: {}, {} hit triangles, {} sockets in {} ms", out.size(), triangles,
                mounts, (System.nanoTime() - start) / 1_000_000);
        return out;
    }

    private static final Set<NodeRole> KIT_ROLES = EnumSet.of(NodeRole.SEAT, NodeRole.VIEW, NodeRole.BOLT, NodeRole.EJECT,
            NodeRole.SIGHT, NodeRole.SIGHT_LENS, NodeRole.HIT, NodeRole.HIT_SURFACE, NodeRole.HAND, NodeRole.BELT);

    static ModelData build(ResourceLocation id, JsonObject vehicle) throws IOException {
        if (!vehicle.has("model")) {
            throw new IllegalArgumentException("no model");
        }
        ResourceLocation modelId = Ids.parse(vehicle.get("model").getAsString());
        List<ModelData.Graft> grafts = new ArrayList<>();
        if (vehicle.has("parts")) {
            for (JsonElement element : vehicle.getAsJsonArray("parts")) {
                JsonObject part = element.getAsJsonObject();
                if (part.has("mounts")) {
                    for (JsonElement entry : part.getAsJsonArray("mounts")) {
                        JsonObject mount = entry.getAsJsonObject();
                        grafts.add(new ModelData.Graft(part.get("id").getAsString(),
                                Ids.parse(mount.get("model").getAsString()), mount.get("node").getAsString(),
                                mount.has("kit") ? Ids.parse(mount.get("kit").getAsString()).toString() : null));
                    }
                }
            }
        }
        Grafted grafted = grafted(modelId, grafts);
        GltfReader.Model gltf = grafted.gltf();
        List<String> kitOf = grafted.kitOf();
        ViewHide.validate(vehicle, gltf, kitOf);
        String source = modelId.toString();
        ModelRig rig = ModelRig.of(source, gltf.nodes());

        List<ModelMounts.Link> links = new ArrayList<>();
        List<ModelMounts.Mount> mounts = new ArrayList<>();
        List<VehicleLight> lights = new ArrayList<>();
        List<ModelMounts.Wheel> wheels = new ArrayList<>();
        List<RiderHand> hands = new ArrayList<>();
        Set<String> seats = seats(vehicle);
        for (int i = 0; i < gltf.nodes().size(); i++) {
            GltfReader.Node node = gltf.nodes().get(i);
            NodeRole role = NodeRole.of(node.role());
            links.add(new ModelMounts.Link(node.name(), node.parent(), node.world()));
            if (node.meta().has("road_wheel") && node.meta().get("road_wheel").getAsBoolean()) {
                if (role != null || node.triangles().length == 0) {
                    throw new IllegalArgumentException(source + ": road_wheel " + node.name()
                            + " must be a drawn mesh node without a role");
                }
                wheels.add(new ModelMounts.Wheel(node.name(), node.origin()));
            }
            if (kitOf.get(i) != null && role != null && !KIT_ROLES.contains(role)) {
                throw new IllegalArgumentException(source + ": node " + node.name() + " (" + role.key()
                        + ") in the mount of kit " + kitOf.get(i) + "; kit mounts carry " + KIT_ROLES + " nodes only");
            }
            if (role == NodeRole.LIGHT) {
                lights.add(VehicleLight.read(i, node.name(), node.meta()));
            } else if (role == NodeRole.HAND || role == NodeRole.FOOT) {
                RiderHand hand = RiderHand.read(i, node.name(), node.iface(), role == NodeRole.FOOT, node.meta(),
                        kitOf.get(i), seats);
                if (hand != null) {
                    hands.add(hand);
                }
            } else if (role != null && role.kind == NodeRole.Kind.SOCKET) {
                float[] world = node.triangles().clone();
                Vector3f v = new Vector3f();
                for (int t = 0; t < world.length; t += 3) {
                    node.world().transformPosition(v.set(world[t], world[t + 1], world[t + 2]));
                    world[t] = v.x;
                    world[t + 1] = v.y;
                    world[t + 2] = v.z;
                }
                mounts.add(new ModelMounts.Mount(i, node.name(), role, node.iface(),
                        node.meta().has("index") ? node.meta().get("index").getAsInt() : -1, node.origin(),
                        node.rotation(), node.world().getScale(new Vector3f()), world, kitOf.get(i)));
            }
        }
        ModelMounts modelMounts = new ModelMounts(List.copyOf(links), List.copyOf(mounts), List.copyOf(wheels), rig);
        ClipRig clips = ClipRig.of(gltf);
        if (vehicle.has("hitbox") && !vehicle.get("hitbox").getAsBoolean()) {
            return new ModelData(source, rig, null, modelMounts, clips, List.copyOf(lights), List.copyOf(hands),
                    List.copyOf(grafts));
        }
        return new ModelData(source, rig, hitMesh(source, gltf, rig, kitOf), modelMounts, clips, List.copyOf(lights),
                List.copyOf(hands), List.copyOf(grafts));
    }

    private static Set<String> seats(JsonObject vehicle) {
        Set<String> seats = new HashSet<>();
        if (vehicle.has("parts")) {
            for (JsonElement element : vehicle.getAsJsonArray("parts")) {
                JsonObject part = element.getAsJsonObject();
                if (!part.has("is_seat") || part.get("is_seat").getAsBoolean()) {
                    seats.add(part.get("id").getAsString());
                }
            }
        }
        return seats;
    }

    /** @param kitOf per node: kit of the kit-scoped mount it was grafted from, else null */
    public record Grafted(GltfReader.Model gltf, List<String> kitOf) {
    }

    /** {@code modelId} with {@code grafts} applied in order: node indices = {@link HitMesh#nodes}. */
    public static Grafted grafted(ResourceLocation modelId, List<ModelData.Graft> grafts) throws IOException {
        GltfReader.Model gltf = gltf(modelId);
        List<String> kitOf = new ArrayList<>(Collections.nCopies(gltf.nodes().size(), (String) null));
        for (ModelData.Graft graft : grafts) {
            gltf = graft(gltf, gltf(graft.model()), graft.node(), graft.part());
            while (kitOf.size() < gltf.nodes().size()) {
                kitOf.add(graft.kit());
            }
        }
        return new Grafted(gltf, Collections.unmodifiableList(kitOf)); // nulls: List.copyOf refuses them
    }

    /** @param kitOf per node: kit of the kit-scoped mount it was grafted from, else null */
    public static HitMesh hitMesh(String source, GltfReader.Model gltf, ModelRig rig, List<String> kitOf) {
        List<String> plates = new ArrayList<>();
        short[] plateOf = new short[gltf.materials().size()];
        boolean[] decor = new boolean[plateOf.length];
        byte[] surfaces = new byte[plateOf.length];
        for (int m = 0; m < plateOf.length; m++) {
            Matcher matcher = PLATE.matcher(gltf.materials().get(m));
            if (matcher.find()) {
                int at = plates.indexOf(matcher.group(1));
                if (at < 0) {
                    at = plates.size();
                    plates.add(matcher.group(1));
                }
                plateOf[m] = (short) (at + 1);
            }
            decor[m] = DECOR.matcher(gltf.materials().get(m)).find();
            surfaces[m] = (byte) SurfaceMaterial.of(gltf.materials().get(m)).ordinal();
        }

        // Marker: role node (not frame) or under one; never hit surface unless a surface override.
        boolean[] marker = new boolean[gltf.nodes().size()];
        for (int i = 0; i < marker.length; i++) {
            GltfReader.Node node = gltf.nodes().get(i);
            NodeRole role = NodeRole.of(node.role());
            marker[i] = role != null && role.kind != NodeRole.Kind.FRAME || node.parent() >= 0 && marker[node.parent()];
        }
        // Surface override (hit_surface, collider "hit"): replaces its parent's drawn subtree.
        boolean[] surface = new boolean[marker.length];
        boolean[] replacing = new boolean[marker.length];
        for (int n = 0; n < marker.length; n++) {
            GltfReader.Node node = gltf.nodes().get(n);
            NodeRole role = NodeRole.of(node.role());
            surface[n] = role == NodeRole.HIT_SURFACE || role == NodeRole.COLLIDER && node.meta().has("hit")
                    && node.meta().get("hit").getAsBoolean();
            if (surface[n]) {
                if (node.parent() < 0) {
                    throw new IllegalArgumentException(source + ": hit surface " + node.name() + " has no parent to replace");
                }
                replacing[node.parent()] = true;
            }
        }
        boolean[] replaced = new boolean[marker.length];
        for (int n = 0; n < marker.length; n++) {
            int parent = gltf.nodes().get(n).parent();
            boolean above = parent >= 0 && replaced[parent];
            if (replacing[n] && above) {
                throw new IllegalArgumentException(source + ": hit surface under " + gltf.nodes().get(n).name()
                        + " inside a subtree another hit surface replaces");
            }
            replaced[n] = replacing[n] || above;
        }

        List<HitMesh.Node> nodes = new ArrayList<>();
        boolean[] carried = new boolean[marker.length]; // disc of the node or of one above it covers it
        for (int n = 0; n < marker.length; n++) {
            GltfReader.Node node = gltf.nodes().get(n);
            NodeRole role = NodeRole.of(node.role());
            boolean frame = role != null && role.kind == NodeRole.Kind.FRAME;
            JsonObject meta = role == null || frame || role == NodeRole.HIT || role == NodeRole.HIT_SURFACE
                    ? node.meta() : new JsonObject();
            for (String key : meta.keySet()) {
                if (!HIT_KEYS.contains(key) && !(frame && FRAME_KEYS.contains(key))) {
                    throw new IllegalArgumentException(source + ": node " + node.name() + ": unknown key " + key);
                }
            }
            boolean module = role == NodeRole.HIT;
            String component = meta.has("system") ? meta.get("system").getAsString() : "";
            if (module && component.isEmpty()) {
                throw new IllegalArgumentException(source + ": hit node " + node.name() + " names no system");
            }
            if (!component.isEmpty() && !component.equalsIgnoreCase("none") && ComponentKind.byName(component) == null) {
                throw new IllegalArgumentException(source + ": node " + node.name() + ": system " + component
                        + "; expected " + ComponentKind.names() + " or none");
            }
            boolean skip = !surface[n] && (marker[n] ? !module : replaced[n])
                    || meta.has("skip") && meta.get("skip").getAsBoolean();
            float health = meta.has("health") ? meta.get("health").getAsFloat() : 0;
            float rha = meta.has("rha") ? meta.get("rha").getAsFloat() : Float.NaN;
            if (meta.has("rha") && (!module || !(rha >= 0))) {
                throw new IllegalArgumentException(source + ": node " + node.name() + ": rha " + (module ? rha
                        + " must be >= 0" : "is for hit modules only"));
            }
            String spin = meta.has("spin") ? meta.get("spin").getAsString().toLowerCase(Locale.ROOT) : "";
            if (!spin.isEmpty() && !spin.equals("cw") && !spin.equals("ccw")) {
                throw new IllegalArgumentException(source + ": node " + node.name() + ": spin " + spin
                        + "; expected cw or ccw");
            }
            Quaternionf rotation = node.rotation();
            Vector3f origin = node.origin();
            // Node frame = rigid part of the world matrix; scale goes into the vertices.
            Matrix4f toFrame = new Matrix4f().translationRotate(origin, rotation).invert().mul(node.world());
            int[] faceMaterials = skip ? new int[0] : node.materials().clone();
            float[] tris = skip ? new float[0] : node.triangles().clone();
            int kept = 0;
            for (int t = 0; t < faceMaterials.length; t++) {
                if (faceMaterials[t] < 0 || !decor[faceMaterials[t]]) {
                    System.arraycopy(tris, t * 9, tris, kept * 9, 9);
                    faceMaterials[kept++] = faceMaterials[t];
                }
            }
            if (kept < faceMaterials.length) {
                tris = Arrays.copyOf(tris, kept * 9);
                faceMaterials = Arrays.copyOf(faceMaterials, kept);
            }
            Vector3f v = new Vector3f();
            for (int i = 0; i < tris.length; i += 3) {
                toFrame.transformPosition(v.set(tris[i], tris[i + 1], tris[i + 2]));
                tris[i] = v.x;
                tris[i + 1] = v.y;
                tris[i + 2] = v.z;
            }
            boolean swept = meta.has("swept") ? meta.get("swept").getAsBoolean() : !module && spins(gltf.nodes(), node);
            TriangleBvh mesh = null;
            HitMesh.Disc disc = null;
            carried[n] = swept && !meta.has("system") && node.parent() >= 0 && carried[node.parent()];
            if (tris.length > 0 && swept) {
                if (!carried[n]) {
                    disc = disc(sweeping(gltf.nodes(), marker, n, tris));
                    carried[n] = true;
                }
            } else if (tris.length > 0) {
                short[] facePlate = new short[tris.length / 9];
                byte[] faceSurface = new byte[facePlate.length];
                for (int t = 0; t < facePlate.length; t++) {
                    int m = faceMaterials[t];
                    facePlate[t] = m < 0 ? 0 : plateOf[m];
                    faceSurface[t] = m < 0 ? 0 : surfaces[m];
                }
                mesh = new TriangleBvh(tris, facePlate, faceSurface);
            }
            nodes.add(new HitMesh.Node(node.name(), node.parent(), module, rig.nodeFrame()[n], component,
                    meta.has("side") ? meta.get("side").getAsString() : "",
                    meta.has("unit") ? meta.get("unit").getAsString() : "", spin, health, rha, rotation, origin, mesh, disc,
                    kitOf.get(n)));
        }
        return new HitMesh(source, List.copyOf(nodes), List.copyOf(plates));
    }

    static GltfReader.Model gltf(ResourceLocation modelId) throws IOException {
        byte[] file = asset(modelId).orElseThrow(() -> new IOException("model " + modelId + " in no pack"));
        String dir = modelId.getPath().contains("/")
                ? modelId.getPath().substring(0, modelId.getPath().lastIndexOf('/') + 1) : "";
        return GltfReader.read(file, (uri, location) -> {
            ResourceLocation buffer = uri != null
                    ? Ids.of(modelId.getNamespace(), dir + uri)
                    : Ids.parse(location);
            return asset(buffer).orElseThrow(() -> new IOException("buffer " + buffer + " of " + modelId + " missing"));
        });
    }

    /** Ours first, then any other mod's wflib packs (a kit model from MineAssault's). */
    private static Optional<byte[]> asset(ResourceLocation id) throws IOException {
        Optional<byte[]> own = CombinedAssault.packs().asset(id);
        if (own.isPresent()) {
            return own;
        }
        for (PackHost host : PackHosts.all()) {
            if (host != CombinedAssault.packs()) {
                Optional<byte[]> other = host.asset(id);
                if (other.isPresent()) {
                    return other;
                }
            }
        }
        return Optional.empty();
    }

    /** {@code mount}'s roots re-parented under node {@code at}; its part-target sockets without an interface => {@code part}; its clips appended. */
    static GltfReader.Model graft(GltfReader.Model base, GltfReader.Model mount, String at, String part) {
        int attach = -1;
        for (int i = 0; i < base.nodes().size(); i++) {
            if (base.nodes().get(i).name().equals(at)) {
                if (attach >= 0) {
                    throw new IllegalArgumentException("mount node " + at + " of part " + part + " is not unique");
                }
                attach = i;
            }
        }
        if (attach < 0) {
            throw new IllegalArgumentException("part " + part + " mounts on node " + at + ", which the model lacks");
        }
        Matrix4f world = base.nodes().get(attach).world();
        int nodeBase = base.nodes().size();
        int materialBase = base.materials().size();
        List<GltfReader.Node> nodes = new ArrayList<>(base.nodes());
        for (GltfReader.Node node : mount.nodes()) {
            int[] materials = node.materials().clone();
            for (int t = 0; t < materials.length; t++) {
                materials[t] = materials[t] < 0 ? -1 : materials[t] + materialBase;
            }
            NodeRole role = NodeRole.of(node.role());
            if (role == NodeRole.BODY || role == NodeRole.PART || role == NodeRole.PITCH) {
                throw new IllegalArgumentException("mount model of part " + part + ": " + role.key() + " node "
                        + node.name());
            }
            String iface = PART_TARGET.contains(role) && node.iface().isEmpty() ? part : node.iface();
            nodes.add(new GltfReader.Node(node.name(), node.parent() < 0 ? attach : node.parent() + nodeBase,
                    new Matrix4f(world).mul(node.world()), node.parent() < 0 ? new Matrix4f(node.world()) : node.local(),
                    node.triangles(), materials, node.primitives(), node.role(), iface, node.meta()));
        }
        List<String> materials = new ArrayList<>(base.materials());
        materials.addAll(mount.materials());
        List<GltfReader.Look> looks = new ArrayList<>(base.looks());
        looks.addAll(mount.looks());
        BitSet undrawn = (BitSet) base.undrawn().clone();
        mount.undrawn().stream().forEach(n -> undrawn.set(n + nodeBase));
        List<GltfReader.Clip> clips = new ArrayList<>(base.clips());
        for (GltfReader.Clip clip : mount.clips()) {
            List<GltfReader.Channel> channels = new ArrayList<>(clip.channels().size());
            for (GltfReader.Channel c : clip.channels()) {
                channels.add(new GltfReader.Channel(c.node() + nodeBase, c.path(), c.times(), c.values(), c.step()));
            }
            clips.add(new GltfReader.Clip(PartClipTracks.mountClip(clip.name(), part), clip.duration(),
                    List.copyOf(channels)));
        }
        return new GltfReader.Model(List.copyOf(nodes), List.copyOf(materials), List.copyOf(clips), List.copyOf(looks),
                undrawn);
    }

    /** {@code own} + triangles of the nodes {@code n} carries round (jointed blades), frame of {@code n}, bind pose. */
    private static float[] sweeping(List<GltfReader.Node> all, boolean[] marker, int n, float[] own) {
        Matrix4f toFrame = new Matrix4f().translationRotate(all.get(n).origin(), all.get(n).rotation()).invert();
        boolean[] under = new boolean[all.size()];
        under[n] = true;
        float[] out = own;
        Vector3f v = new Vector3f();
        for (int i = n + 1; i < under.length; i++) {
            GltfReader.Node node = all.get(i);
            under[i] = node.parent() >= 0 && under[node.parent()] && !marker[i] && !node.meta().has("system");
            if (!under[i]) {
                continue;
            }
            Matrix4f m = new Matrix4f(toFrame).mul(node.world());
            float[] tris = node.triangles();
            int at = out.length;
            out = Arrays.copyOf(out, at + tris.length);
            for (int k = 0; k < tris.length; k += 3) {
                m.transformPosition(v.set(tris[k], tris[k + 1], tris[k + 2]));
                out[at + k] = v.x;
                out[at + k + 1] = v.y;
                out[at + k + 2] = v.z;
            }
        }
        return out;
    }

    private static HitMesh.Disc disc(float[] tris) {
        float[] b = bounds(tris);
        int axis = 0;
        for (int a = 1; a < 3; a++) {
            if (b[a + 3] - b[a] < b[axis + 3] - b[axis]) {
                axis = a;
            }
        }
        int u = (axis + 1) % 3;
        int w = (axis + 2) % 3;
        float radius = 0;
        for (int i = 0; i < tris.length; i += 3) {
            radius = Math.max(radius, (float) Math.hypot(tris[i + u], tris[i + w]));
        }
        float lo = Float.MAX_VALUE;
        float hi = -Float.MAX_VALUE;
        for (int i = 0; i < tris.length; i += 3) {
            if (Math.hypot(tris[i + u], tris[i + w]) > BLADE_SPAN * radius) {
                lo = Math.min(lo, tris[i + axis]);
                hi = Math.max(hi, tris[i + axis]);
            }
        }
        float mid = (lo + hi) / 2;
        float half = Math.max((hi - lo) / 2, DISC_THICKNESS / 2);
        return new HitMesh.Disc(axis, radius, mid - half, mid + half);
    }

    private static float[] bounds(float[] values) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < values.length; i += 3) {
            for (int a = 0; a < 3; a++) {
                b[a] = Math.min(b[a], values[i + a]);
                b[a + 3] = Math.max(b[a + 3], values[i + a]);
            }
        }
        return b;
    }

    /** Nearest system of self and ancestors is a rotor kind. */
    private static boolean spins(List<GltfReader.Node> all, GltfReader.Node node) {
        for (GltfReader.Node at = node; at != null; at = at.parent() < 0 ? null : all.get(at.parent())) {
            if (at.meta().has("system")) {
                String system = at.meta().get("system").getAsString();
                ComponentKind kind = system.equalsIgnoreCase("none") ? null : ComponentKind.byName(system);
                return kind == ComponentKind.ROTOR || kind == ComponentKind.TAIL_ROTOR;
            }
        }
        return false;
    }
}
