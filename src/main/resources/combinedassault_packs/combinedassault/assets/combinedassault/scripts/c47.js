var IDLE_DEGREES = 20;  // a tick
var FULL_DEGREES = 52;
var UNITS = [["prop_l", "left engine 1"], ["prop_r", "right engine 2"]];

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var power = context.getPower();
    var rate = Math.min(power / 15, 1) * IDLE_DEGREES + power / 100 * (FULL_DEGREES - IDLE_DEGREES);
    for (var i = 0; i < 2; i++) {
        var alive = context.getSystemEffectiveness(UNITS[i][1]) > 0;
        var angle = (context.getFloat("prop_angle_" + i, i * 23) + (alive ? rate * passed : 0)) % 360;
        context.setFloat("prop_angle_" + i, angle);
        builder.setRotation(UNITS[i][0], 0, 0, angle);
    }
    // benches fold up against the walls for a vehicle in the hold
    var fold = context.getFloat("fold", 0);
    fold += ((context.isHoldTaken() ? 1 : 0) - fold) * Math.min(1, passed * 0.15);
    context.setFloat("fold", fold);
    builder.setRotation("bench_l", 0, 0, -86 * fold);
    builder.setRotation("bench_r", 0, 0, 86 * fold);
    builder.setRotation("bench_l_legs", 0, 0, 84 * fold);
    builder.setRotation("bench_r_legs", 0, 0, -84 * fold);
    return builder;
}
