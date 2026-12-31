var IDLE_DEGREES = 14;  // a tick
var FULL_DEGREES = 43;
var UNITS = [["prop_l", "left engine 1", 1], ["prop_r", "right engine 2", -1]];

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var power = context.getPower();
    var rate = Math.min(power / 15, 1) * IDLE_DEGREES + power / 100 * (FULL_DEGREES - IDLE_DEGREES);
    for (var i = 0; i < 2; i++) {
        var alive = context.getSystemEffectiveness(UNITS[i][1]) > 0;
        var angle = (context.getFloat("prop_angle_" + i, i * 13) + (alive ? rate * passed : 0)) % 360;
        context.setFloat("prop_angle_" + i, angle);
        builder.setRotation(UNITS[i][0], 0, 0, UNITS[i][2] * angle);
    }
    return builder;
}
