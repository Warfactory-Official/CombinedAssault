var IDLE_DEGREES = 14;  // a tick
var FULL_DEGREES = 43;  // six blades: over 90 a frame at 30 fps reads as turning backwards
var UNITS = ["left engine 2", "left engine 1", "right engine 3", "right engine 4"];

function eased(context, name, on, passed) {
    var target = on ? 1 : 0;
    var value = context.getFloat(name, target);
    value += Math.max(-passed * 0.15, Math.min(passed * 0.15, target - value));
    context.setFloat(name, value);
    return value;
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var power = context.getPower();
    var rate = Math.min(power / 15, 1) * IDLE_DEGREES + power / 100 * (FULL_DEGREES - IDLE_DEGREES);
    for (var i = 0; i < 4; i++) {
        var alive = context.getSystemEffectiveness(UNITS[i]) > 0;
        var angle = (context.getFloat("prop_angle_" + i, i * 13) + (alive ? rate * passed : 0)) % 360;
        context.setFloat("prop_angle_" + i, angle);
        builder.setRotation("prop_" + (i + 1), 0, 0, angle);
    }
    builder.setRotation("ramp", context.getPartXRot("ramp"), 0, 0);
    builder.setRotation("lever_flaps", 45 * (1 - context.getPartXRot("flaps") / 35), 0, 0);
    builder.setRotation("gear_handle", -25 + 50 * eased(context, "gear", context.isPartOn("landing_gear"), passed), 0, 0);
    return builder;
}
