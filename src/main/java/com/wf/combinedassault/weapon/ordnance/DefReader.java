package com.wf.combinedassault.weapon.ordnance;

import com.google.gson.JsonObject;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Strict object reader: {@link #end} throws on every key nothing asked for. */
final class DefReader {
    private final JsonObject json;
    private final Set<String> known = new HashSet<>();

    DefReader(JsonObject json) {
        this.json = json;
    }

    boolean has(String key) {
        known.add(key);
        return json.has(key);
    }

    String str(String key) {
        known.add(key);
        return GsonHelper.getAsString(json, key);
    }

    @Nullable
    ResourceLocation id(String key) {
        return has(key) ? Ids.parse(str(key)) : null;
    }

    /** {@code >= 0}, required. */
    double num(String key) {
        known.add(key);
        double v = GsonHelper.getAsDouble(json, key);
        if (!(v >= 0) || Double.isInfinite(v)) {
            throw new IllegalArgumentException(key + " " + v + " not >= 0");
        }
        return v;
    }

    double num(String key, double absent) {
        return has(key) ? num(key) : absent;
    }

    /** {@code > 0}, required. */
    double pos(String key) {
        double v = num(key);
        if (v == 0) {
            throw new IllegalArgumentException(key + " must be > 0");
        }
        return v;
    }

    double pos(String key, double absent) {
        return has(key) ? pos(key) : absent;
    }

    int count(String key, int absent) {
        double v = pos(key, absent);
        if (v != Math.rint(v)) {
            throw new IllegalArgumentException(key + " " + v + " not whole");
        }
        return (int) v;
    }

    /** {@code #rrggbb}. */
    int rgb(String key, int absent) {
        if (!has(key)) {
            return absent;
        }
        String s = str(key);
        if (!s.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(key + " " + s + " not #rrggbb");
        }
        return Integer.parseInt(s.substring(1), 16);
    }

    <E extends Enum<E>> E choice(String key, Class<E> type, @Nullable E absent) {
        if (absent != null && !has(key)) {
            return absent;
        }
        String s = str(key);
        for (E e : type.getEnumConstants()) {
            if (e.name().toLowerCase(Locale.ROOT).equals(s)) {
                return e;
            }
        }
        Set<String> names = new TreeSet<>();
        for (E e : type.getEnumConstants()) {
            names.add(e.name().toLowerCase(Locale.ROOT));
        }
        throw new IllegalArgumentException(key + " " + s + " not one of " + names);
    }

    @Nullable
    DefReader object(String key) {
        return has(key) ? new DefReader(GsonHelper.getAsJsonObject(json, key)) : null;
    }

    void end() {
        Set<String> unknown = new TreeSet<>(json.keySet());
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("unknown keys " + unknown + "; valid " + new TreeSet<>(known));
        }
    }
}
