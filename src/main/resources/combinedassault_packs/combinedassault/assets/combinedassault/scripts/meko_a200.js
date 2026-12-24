var WHEEL_DEGREES = 220;
var LEVER_TRAVEL = 26;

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
    builder.setRotation("helm_lever", eased(context, "lever", context.getThrottle(), passed * 0.2) * LEVER_TRAVEL, 0, 0);
    var shaft = (context.getShaft() * 24) % 360;                                      // bow -X
    builder.setRotation("PROPELLER_PORT_SPIN", shaft, 0, 0);
    builder.setRotation("PROPELLER_STARBOARD_SPIN", -shaft, 0, 0);
    builder.setRotation("RUDDER_PORT_YAW", 0, context.getRudder() * 30, 0);
    builder.setRotation("RUDDER_STARBOARD_YAW", 0, context.getRudder() * 30, 0);
    builder.setRotation("SURVEILLANCE_RADAR_YAW", 0, (now * 3.6) % 360, 0);
    return builder;
}
