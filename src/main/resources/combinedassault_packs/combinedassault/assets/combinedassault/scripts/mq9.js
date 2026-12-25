var PROP_DEGREES_PER_TICK = 48;

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("prop_time", now), 0), 4);
    context.setFloat("prop_time", now);
    var rate = context.getEngineSpeed() > 0 ? PROP_DEGREES_PER_TICK * context.getThrottleLevel() / 100 : 0;
    var angle = (context.getFloat("prop_angle", 0) + rate * passed) % 360;
    context.setFloat("prop_angle", angle);
    builder.setRotation("propeller", 0, 0, angle);
    for (var slot = 0; slot < 6; slot++) {
        context.setBoneVisible("fim92_adapter_" + slot, context.getStationRound("pylons", slot).indexOf("missile_fim_92") >= 0);
    }
    return builder;
}
