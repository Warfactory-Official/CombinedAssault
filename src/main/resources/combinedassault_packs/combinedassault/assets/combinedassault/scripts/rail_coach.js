// Plug doors (model: tools/internal/model_rail.py coach_door, whose numbers these are). Blocks; a pose wants sixteenths.
var PLUG = 0.075, SLIDE = 0.92, OUT = 0.25;

function ease(t) {
    t = Math.max(0, Math.min(1, t));
    return t * t * (3 - 2 * t);
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var t = context.getDoorsOpened(), out = PLUG * ease(t / OUT) * 16, along = SLIDE * ease((t - OUT) / (1 - OUT)) * 16;
    builder.setTranslation("door_fl", out, 0, -along);
    builder.setTranslation("door_fr", -out, 0, -along);
    builder.setTranslation("door_rl", out, 0, along);
    builder.setTranslation("door_rr", -out, 0, along);
    return builder;
}
