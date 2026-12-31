var IDLE_DEGREES = 20;  // a tick
var FULL_DEGREES = 85;  // two blades: 180 a tick at 20 fps stands still

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var power = context.getPower();
    var rate = Math.min(power / 15, 1) * IDLE_DEGREES + power / 100 * (FULL_DEGREES - IDLE_DEGREES);
    var angle = (context.getFloat("prop_angle", 0) + rate * passed) % 360;
    context.setFloat("prop_angle", angle);
    builder.setRotation("prop", 0, 0, angle);
    return builder;
}
