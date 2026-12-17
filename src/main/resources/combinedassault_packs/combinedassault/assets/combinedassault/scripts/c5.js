// C-5 fans and ramp (model: tools/internal/exterior_c5.py).
var IDLE_DEGREES = 8;   // a tick, engines at idle
var FULL_DEGREES = 21;  // a tick, full throttle: more reads as turning backwards between frames

function eased(context, name, on, passed) {
    var target = on ? 1 : 0;
    var value = context.getFloat(name, target);
    value += Math.max(-passed * 0.15, Math.min(passed * 0.15, target - value));
    context.setFloat(name, value);
    return value;
}

// the hull's pool ids: engines 1 and 2 are on the port wing
function engine(unit) {
    return (unit <= 2 ? "left engine " : "right engine ") + unit;
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("fan_time", now), 0), 4);
    context.setFloat("fan_time", now);
    var power = context.getPower();  // 0..100, spools up and coasts down with the engines
    var rate = Math.min(power / 15, 1) * IDLE_DEGREES + power / 100 * (FULL_DEGREES - IDLE_DEGREES);
    var units = [2, 3, 1, 4];        // fan_0..3 (left and right inner, then outer): their engine damage pools
    for (var i = 0; i < 4; i++) {
        var alive = context.getSystemEffectiveness(engine(units[i])) > 0;
        var angle = (context.getFloat("fan_angle_" + i, i * 7) + (alive ? rate * passed : 0)) % 360;
        context.setFloat("fan_angle_" + i, angle);
        // the hinges of the two wings face opposite ways
        builder.setRotation("fan_" + i, i % 2 === 0 ? angle : -angle, 0, 0);
    }
    builder.setRotation("ramp", context.getPartXRot("ramp"), 0, 0);
    // flight deck: the flap lever follows the flaps, the gear and spoiler handles their switches
    builder.setRotation("lever_flaps", 45 * (1 - context.getPartXRot("flaps") / 35), 0, 0);
    builder.setRotation("lever_spoiler", 40 * (1 - eased(context, "spoiler", context.isPartOn("airbrake"), passed)), 0, 0);
    builder.setRotation("gear_handle", -30 + 60 * eased(context, "gear", context.isPartOn("landing_gear"), passed), 0, 0);
    // a fire handle hangs down from the glareshield while its engine is dead
    for (var unit = 1; unit <= 4; unit++) {
        var dead = context.getSystemEffectiveness(engine(unit)) <= 0;
        var out = eased(context, "fire_" + unit, dead, passed);
        builder.setRotation("fire_handle_" + unit, -60 * out, 0, 0);
    }
    return builder;
}
