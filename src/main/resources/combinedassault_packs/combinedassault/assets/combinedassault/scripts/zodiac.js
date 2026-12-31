var STEER = 30;
var IDLE_DEGREES = 16;  // a tick
var FULL_DEGREES = 38;  // three blades: over 120 a frame at 30 fps reads as turning backwards

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("time", now), 0), 4);
    context.setFloat("time", now);
    var target = context.getRudder();
    var rudder = context.getFloat("rudder", target);
    rudder += Math.max(-0.2 * passed, Math.min(0.2 * passed, target - rudder));
    context.setFloat("rudder", rudder);
    builder.setRotation("motor", 0, rudder * STEER, 0);
    var throttle = context.getThrottle();
    var turning = context.getPower() > 5 && Math.abs(throttle) > 0.02 ? throttle * FULL_DEGREES + (throttle > 0 ? 1 : -1) * IDLE_DEGREES : 0;
    var angle = (context.getFloat("prop", 0) + turning * passed) % 360;
    context.setFloat("prop", angle);
    builder.setRotation("prop", 0, 0, angle);
    return builder;
}
