package com.wf.combinedassault.tether.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.render.gem.VehicleLines;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.tether.Tether;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.rope.RopeCurve;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

@OnlyIn(Dist.CLIENT)
final class TetherLines {

    private static final ResourceLocation TEXTURE = CombinedAssault.modLocation("textures/entity/tether.png");
    private static final float RADIUS = 0.03f;
    /** Rope drawn / gap, up to {@link Tether#LENGTH}: the rest stays on the reel. */
    private static final double SLACK = 1.01;

    private TetherLines() {
    }

    static List<VehicleLines.Line> of(AbstractVehicle vehicle, float partialTick) {
        if (!(vehicle instanceof RocketVehicle ship) || ship.tethers().isEmpty()) {
            return List.of();
        }
        List<VehicleLines.Line> lines = new ArrayList<>();
        Vec3 from = Tether.anchor(ship, partialTick);
        for (String key : Nbt.keys(ship.tethers())) {
            if (ship.level().getEntity(Integer.parseInt(key)) instanceof Player player) {
                Vec3 to = Tether.waist(player, partialTick);
                Vector3f chord = to.subtract(from).toVector3f();
                if (chord.length() <= Tether.LENGTH + Tether.SNAP) {
                    Vector3f bow = bow(ship, chord, partialTick);
                    float length = (float) Math.min(chord.length() * SLACK, Tether.LENGTH);
                    float sag = RopeCurve.sagForLength(0, 0, 0, chord.x, chord.y, chord.z, bow.x, bow.y, bow.z, length);
                    lines.add(new VehicleLines.Line(player.getId(), from, to, bow, sag, RADIUS, TEXTURE));
                }
            }
        }
        return lines;
    }

    private static Vector3f bow(RocketVehicle ship, Vector3f chord, float partialTick) {
        Vector3f along = chord.normalize(new Vector3f());
        Vector3f nose = ship.rotYXZ(partialTick).transform(new Vector3f(0, 1, 0));
        Vector3f side = ship.rotYXZ(partialTick).transform(new Vector3f(0, 0, 1));
        nose.sub(along.mul(nose.dot(along), new Vector3f()));
        side.sub(along.mul(side.dot(along), new Vector3f()));
        return nose.add(side.mul(0.3f)).normalize();
    }
}
