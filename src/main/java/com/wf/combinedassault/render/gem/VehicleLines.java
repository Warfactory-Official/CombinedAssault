package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Ropes other systems hang on vehicles, drawn by both vehicle draw paths. */
@OnlyIn(Dist.CLIENT)
public final class VehicleLines {

    /**
     * @param key  tells a vehicle's lines apart from one frame to the next
     * @param from end, world
     * @param to   end, world
     * @param bow  unit, the way it curves
     * @param sag  blocks off the chord at most
     */
    public record Line(int key, Vec3 from, Vec3 to, Vector3f bow, float sag, float radius, ResourceLocation texture) {
    }

    @FunctionalInterface
    public interface Source {
        List<Line> of(AbstractVehicle vehicle, float partialTick);
    }

    private static final List<Source> SOURCES = new ArrayList<>();

    private VehicleLines() {
    }

    /** Client startup. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    static List<Line> of(AbstractVehicle vehicle, float partialTick) {
        List<Line> lines = List.of();
        for (Source source : SOURCES) {
            List<Line> more = source.of(vehicle, partialTick);
            if (!more.isEmpty()) {
                lines = lines.isEmpty() ? more : Stream.concat(lines.stream(), more.stream()).toList();
            }
        }
        return lines;
    }
}
