var FULL_DEGREES = 60;  // a tick; three blades: over 60 a frame reads as turning backwards
var STOP_DEGREES = 3;
var SIDES = [["prop_l", "rotor L", 1], ["prop_r", "rotor R", -1]];

function eased(context, name, on, passed) {
    var target = on ? 1 : 0;
    var value = context.getFloat(name, target);
    value += Math.max(-passed * 0.15, Math.min(passed * 0.15, target - value));
    context.setFloat(name, value);
    return value;
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var tilt = context.getPartXRot("thrust");
    builder.setRotation("nacelle_l", tilt, 0, 0);
    builder.setRotation("nacelle_r", tilt, 0, 0);
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var power = context.getPower();
    for (var i = 0; i < 2; i++) {
        var angle = context.getFloat("spin_" + i, 0);
        if (context.getSystemEffectiveness(SIDES[i][1]) > 0) {
            if (power > 1) {
                angle = (angle + power / 100 * FULL_DEGREES * passed) % 360;
            } else {
                // one blade up: the others would reach into the ground with the nacelles level
                angle = Math.min(angle + STOP_DEGREES * passed, Math.ceil(angle / 120 - 0.0001) * 120) % 360;
            }
        }
        context.setFloat("spin_" + i, angle);
        builder.setRotation(SIDES[i][0], 0, 0, SIDES[i][2] * angle);
    }
    builder.setRotation("ramp", context.getPartXRot("ramp"), 0, 0);
    builder.setRotation("lever_flaps", 45 * (1 - context.getPartXRot("flaps") / 40), 0, 0);
    builder.setRotation("gear_handle", -25 + 50 * eased(context, "gear", context.isPartOn("landing_gear"), passed), 0, 0);
    return builder;
}
