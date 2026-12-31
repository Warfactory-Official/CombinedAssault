// Folds only facing forward; the boom comes round over the last and first second of the mast's 9.
var TURN = 0.05;
function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = Math.min(Math.max(now - context.getFloat("time", now), 0), 4);
    context.setFloat("time", now);
    var up = context.isPartOn("mast");
    var raised = context.getFloat("raised", up ? 180 : 0);
    raised = up ? Math.min(raised + passed, 260) : 0;
    context.setFloat("raised", raised);
    var free = context.getFloat("free", up ? 1 : 0);
    free = raised >= 240 || free > 0 && up ? Math.min(free + TURN * passed, 1) : Math.max(free - TURN * passed, 0);
    context.setFloat("free", free);
    var yaw = context.getPartYRot("operator_r");
    yaw = ((yaw + 180) % 360 + 360) % 360 - 180;
    builder.setRotation("antenna", 0, -yaw * free, 0);
    return builder;
}
