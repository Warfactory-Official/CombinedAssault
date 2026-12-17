// Helm: the wheel turns a turn and a bit lock to lock (+ rudder = starboard = clockwise), the levers follow the telegraph.
var WHEEL_DEGREES = 220;   // at full rudder
var LEVER_NEUTRAL = 3;     // from the modelled pose, which is aft of upright
var LEVER_TRAVEL = 26;     // either side; more ahead than this and the knobs go into the panel

function eased(context, name, target, step) {
    var value = context.getFloat(name, target);
    value += Math.max(-step, Math.min(step, target - value));
    context.setFloat(name, value);
    return value;
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("helm_time", now), 0), 4);
    context.setFloat("helm_time", now);
    builder.setRotation("helm_wheel", 0, 0, -eased(context, "wheel", context.getRudder(), passed * 0.2) * WHEEL_DEGREES);
    builder.setRotation("throttle_levers", LEVER_NEUTRAL + eased(context, "lever", context.getThrottle(), passed * 0.2) * LEVER_TRAVEL, 0, 0);
    return builder;
}
