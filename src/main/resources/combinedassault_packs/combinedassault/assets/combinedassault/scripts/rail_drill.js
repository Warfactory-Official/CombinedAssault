// Cutting head (model: tools/internal/model_rail.py, whose numbers these are). Blocks; a pose wants sixteenths.
var HUB_Y = 2.15;

function updateBones(context) {
    var builder = createPoseBuilder();
    var a = context.getDrillTurned() * 2 * Math.PI;
    builder.setBone("drill", 0, 0, (a * 180 / Math.PI) % 360, HUB_Y * Math.sin(a) * 16, HUB_Y * (1 - Math.cos(a)) * 16, 0);
    return builder;
}
