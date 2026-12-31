var IDLE_DEGREES = 14;  // a tick
var FULL_DEGREES = 40;  // four blades: over 90 a frame at 30 fps reads as turning backwards
var RUDDER = 35;
var WHEEL = 70;         // the hand stays on its spoke
var LEVER = 22;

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
    var turning = context.getPower() > 5 ? throttle * FULL_DEGREES + (Math.abs(throttle) < 0.02 ? 0 : (throttle > 0 ? 1 : -1) * IDLE_DEGREES) : 0;
    var angle = (context.getFloat("prop", 0) + turning * passed) % 360;
    context.setFloat("prop", angle);
    builder.setRotation("prop_l", 0, 0, angle);
    builder.setRotation("prop_r", 0, 0, -angle);
    builder.setRotation("rudder_l", 0, rudder * RUDDER, 0);
    builder.setRotation("rudder_r", 0, rudder * RUDDER, 0);
    builder.setRotation("lever_l", throttle * LEVER, 0, 0);
    builder.setRotation("lever_r", throttle * LEVER, 0, 0);
    builder.setRotation("wheel", 0, 0, -rudder * WHEEL);
    return builder;
}
