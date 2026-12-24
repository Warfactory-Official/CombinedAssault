var IDLE_DEGREES = 16;  // a tick
var FULL_DEGREES = 40;  // four blades: over 90 a frame at 30 fps reads as turning backwards
var RUDDER = 32;
var THRUSTER = 70;
var WHEEL = 55;
var LEVER = 24;

function eased(context, name, target, step) {
    var value = context.getFloat(name, target);
    value += Math.max(-step, Math.min(step, target - value));
    context.setFloat(name, value);
    return value;
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("time", now), 0), 4);
    context.setFloat("time", now);
    var rudder = eased(context, "rudder", context.getRudder(), passed * 0.15);
    var throttle = eased(context, "throttle", context.getThrottle(), passed * 0.15);
    var lift = Math.min(context.getPower() / 15, 1);
    var rate = lift * (IDLE_DEGREES + Math.abs(throttle) * (FULL_DEGREES - IDLE_DEGREES)) * passed;
    var angle = (context.getFloat("prop", 0) + rate) % 360;
    context.setFloat("prop", angle);
    builder.setRotation("prop_l", 0, 0, angle);
    builder.setRotation("prop_r", 0, 0, -angle);
    var sides = ["l", "r"];
    for (var i = 0; i < 2; i++) {
        builder.setRotation("rudder_" + sides[i] + "0", 0, rudder * RUDDER, 0);
        builder.setRotation("rudder_" + sides[i] + "1", 0, rudder * RUDDER, 0);
        builder.setRotation("thruster_" + sides[i], 0, -rudder * THRUSTER, 0);
        builder.setRotation("lever_" + sides[i], throttle * LEVER, 0, 0);
        builder.setRotation("pedal_" + sides[i], rudder * (i === 0 ? -9 : 9), 0, 0);
    }
    builder.setRotation("yoke_wheel", 0, 0, -rudder * WHEEL);
    var sweep = (context.getFloat("radar", 0) + (context.getPower() > 0 ? 7 * passed : 0)) % 360;
    context.setFloat("radar", sweep);
    builder.setRotation("radar", 0, sweep, 0);
    return builder;
}
