package com.wf.combinedassault.weapon.ordnance;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.weapon.pojo.MissileSize;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.core.api.WFLibContent;
import com.wf.wflib.drone.api.StrappedExplosive;
import com.wf.wflib.missile.api.MissileItem;
import com.wf.wflib.packs.api.Pack;
import com.wf.wflib.packs.api.PackHost;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import com.wf.wflib.platform.ids.Ids;

/**
 * Pack-defined munitions, calibres and rounds (WFLib presets + items) + WFLib catalogue requests:
 * every {@code wflib:} item / {@code #wflib:} tag a pack def names, every size tag a missile holder accepts, and what
 * the game tests fire. Mod construction, after {@code PackHosts.register}.
 */
public final class Ordnance {
    private static final Set<ResourceLocation> OWN = ConcurrentHashMap.newKeySet();

    private Ordnance() {
    }

    public static void register() {
        registerPacks();
        // drone_explosive's #c:ammo/rockets/explosive member isn't reachable via requestTag (foreign namespace,
        // not recursed into); request its calibres directly so this doesn't depend on a gun elsewhere wanting them.
        WFLibContent.requestTag(CombinedAssault.MOD_ID + " drone payload", StrappedExplosive.TAG.location());
        WFLibContent.calibres(CombinedAssault.MOD_ID + " drone payload", "rpg7", "pzf3", "73mm_spg9");
        for (Pack pack : CombinedAssault.packs().packs()) {
            requestPack(pack);
        }
        if (List.of(System.getProperty("neoforge.enabledGameTestNamespaces", "").split(","))
                .contains(CombinedAssault.MOD_ID)) {
            requestTests();
        }
    }

    /** Homes on a lock, else the nearest hostile. */
    public static boolean isInterceptor(ItemStack round) {
        return round.getItem() instanceof MissileItem missile && missile.preset().isInterceptor();
    }

    /** Pack-defined munitions, then calibres, then rounds; every problem => one exception. */
    private static void registerPacks() {
        List<String> problems = new ArrayList<>();
        each("munitions", problems, (def, source) -> {
            MunitionDefs.register(def.id(), def.json());
            OWN.add(def.id());
        });
        each("calibres", problems, (def, source) -> {
            Ammo.register(CartridgeDefs.calibre(def.id(), def.json()), source);
            OWN.add(def.id());
        });
        each("rounds", problems, (def, source) -> {
            AmmoVariant round = CartridgeDefs.round(def.id(), def.json());
            if (WFLibContent.defined(WFLibContent.Kind.CALIBRE, round.calibre())) {
                WFLibContent.request(WFLibContent.Kind.CALIBRE, source, round.calibre());
            }
            Ammo.register(round, source);
        });
        if (!problems.isEmpty()) {
            throw CombinedAssault.packs().failure(problems);
        }
    }

    private static void each(String type, List<String> problems, BiConsumer<PackHost.Def, String> register) {
        CombinedAssault.packs().defs(type).forEach((id, def) -> {
            try {
                register.accept(def, CombinedAssault.MOD_ID + " pack " + def.pack().id());
            } catch (RuntimeException e) {
                problems.add(def.pack().id() + ": " + type + " " + id + ": " + e.getMessage());
            }
        });
    }

    /** Preset or calibre a CA pack defined. */
    public static boolean owns(ResourceLocation id) {
        return OWN.contains(id);
    }

    private static void requestPack(Pack pack) {
        Path defs = pack.root().resolve(CombinedAssault.MOD_ID);
        if (!Files.isDirectory(defs)) {
            return;
        }
        String source = CombinedAssault.MOD_ID + " pack " + pack.id();
        try (Stream<Path> walk = Files.walk(defs)) {
            for (Path f : walk.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                scan(source + " " + defs.relativize(f), JsonParser.parseString(Files.readString(f)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(defs.toString(), e);
        }
    }

    private static void scan(String source, JsonElement e) {
        if (e.isJsonArray()) {
            e.getAsJsonArray().forEach(x -> scan(source, x));
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("type") instanceof JsonPrimitive t && t.getAsString().equals("combinedassault:missile_holder")
                    && !o.has("pods")) {
                if (o.has("accepts")) {
                    o.getAsJsonArray("accepts").forEach(a -> sizeTag(source, MissileSize.valueOf(a.getAsString())));
                } else {
                    for (MissileSize size : MissileSize.VALUES) {
                        sizeTag(source, size);
                    }
                }
            }
            o.entrySet().forEach(x -> scan(source, x.getValue()));
        } else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
            String s = e.getAsString();
            if (s.startsWith("#wflib:")) {
                WFLibContent.requestTag(source, Ids.parse(s.substring(1)));
            } else if (s.startsWith("wflib:")) {
                WFLibContent.requestItem(source, Ids.parse(s));
            }
        }
    }

    private static void sizeTag(String source, MissileSize size) {
        WFLibContent.requestTag(source, size.tag().location());
    }

    private static void requestTests() {
        String source = CombinedAssault.MOD_ID + " game tests";
        WFLibContent.calibres(source, "5.56x45", "7.62x51", "12.7x99", "20x102", "40x53", "88x571r", "120mm", "125mm");
        WFLibContent.kinetic(source, "heat", "rap");
        WFLibContent.missiles(source, "cruise", "ballistic", "gmlrs", "gmlrs_aw", "atacms", "interceptor_hypersonic");
        WFLibContent.magazines(source, "ammo_can_12_7x99", "pod_gmlrs", "pod_atacms");
    }
}
