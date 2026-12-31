var IDLE_DEGREES = 20;  // a tick
var FULL_DEGREES = 55;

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
    var wind = (context.getFloat("siren_angle", 0) + Math.min(context.getSpeed() * 24, 50) * passed) % 360;
    context.setFloat("siren_angle", wind);
    builder.setRotation("siren_l", 0, 0, wind);
    builder.setRotation("siren_r", 0, 0, -wind);
    return builder;
}
