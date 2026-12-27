package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.WfAudio;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Sounds of the railway itself; engines and horns belong to the car's def. */
public final class RailSounds {

    public static final SoundSpec ROLL = spec("rail_roll", 0.8F, 0, 96);
    /** One bogie over a rail joint. */
    public static final SoundSpec JOINT = spec("rail_joint", 0.7F, 0.12F, 80);
    public static final SoundSpec CURVE_SQUEAL = spec("rail_curve_squeal", 0.5F, 0, 128);
    public static final SoundSpec BRAKE_SQUEAL = spec("rail_brake_squeal", 0.4F, 0, 128);
    public static final SoundSpec BRAKE_APPLY = spec("rail_brake_apply", 0.6F, 0.1F, 32);
    public static final SoundSpec BRAKE_RELEASE = spec("rail_brake_release", 0.6F, 0.1F, 32);
    /** Both cars of a coupling play it. */
    public static final SoundSpec COUPLE = spec("rail_couple", 0.6F, 0.1F, 96);
    public static final SoundSpec UNCOUPLE = spec("rail_uncouple", 0.6F, 0.1F, 48);
    public static final SoundSpec DERAIL = spec("rail_derail", 1, 0.15F, 256);
    public static final SoundSpec CHUFF = spec("rail_chuff", 1, 0.08F, 160);
    public static final SoundSpec DOOR_OPEN = door("block.iron_door.open");
    public static final SoundSpec DOOR_CLOSE = door("block.iron_door.close");
    public static final SoundSpec DRILL = spec("rail_drill", 1, 0, 160);
    public static final SoundSpec BUFFER = spec("rail_buffer", 1, 0.1F, 128);
    public static final SoundSpec LAY = spec("rail_lay", 0.8F, 0.1F, 64);
    public static final SoundSpec SWITCH = spec("rail_switch", 0.8F, 0.05F, 48);

    /** Loops of the stations. */
    public static final SoundSpec CRANE_TRAVEL = spec("rail_crane_travel", 0.6F, 0, 64);
    public static final SoundSpec CRANE_HOIST = spec("rail_crane_hoist", 0.6F, 0, 64);
    public static final SoundSpec LOADER_LIFT = spec("rail_loader_lift", 0.5F, 0, 48);
    public static final SoundSpec ORE_POUR = spec("rail_ore_pour", 0.8F, 0, 64);
    public static final SoundSpec CHARGE = spec("rail_charge", 0.4F, 0, 32);
    public static final SoundSpec PUMP = spec("rail_pump", 0.4F, 0, 32);
    public static final SoundSpec CHUTE_OPEN = spec("rail_chute_open", 0.7F, 0.08F, 48);
    public static final SoundSpec CHUTE_CLOSE = spec("rail_chute_close", 0.7F, 0.08F, 48);
    public static final SoundSpec GRAB_BITE = spec("rail_grab_bite", 0.8F, 0.1F, 64);
    public static final SoundSpec GRAB_DROP = spec("rail_grab_drop", 0.9F, 0.1F, 64);
    public static final SoundSpec SLING = spec("rail_sling", 0.7F, 0.1F, 48);
    public static final SoundSpec LOAD_DOWN = spec("rail_load_down", 0.8F, 0.1F, 64);
    public static final SoundSpec HOSE_COUPLE = spec("rail_hose_couple", 0.6F, 0.08F, 32);
    public static final SoundSpec HOSE_RELEASE = spec("rail_hose_release", 0.6F, 0.08F, 32);
    public static final SoundSpec CONTACT_ON = spec("rail_contact_on", 0.7F, 0.08F, 48);
    public static final SoundSpec CONTACT_OFF = spec("rail_contact_off", 0.6F, 0.08F, 48);

    private RailSounds() {
    }

    private static SoundSpec spec(String event, float volume, float pitchRandom, float range) {
        return new SoundSpec(CombinedAssault.modLocation(event), volume, 1 - pitchRandom / 2, pitchRandom, range, 0);
    }

    private static SoundSpec door(String event) {
        return new SoundSpec(Ids.withDefaultNamespace(event), 1, 0.8F, 0, 24, 0);
    }

    /** Server: for everyone in range. */
    public static void at(ServerLevel level, Vec3 at, SoundSpec spec) {
        WfAudio.at(level, at, AudioCategory.VEHICLES, List.of(spec));
    }
}
