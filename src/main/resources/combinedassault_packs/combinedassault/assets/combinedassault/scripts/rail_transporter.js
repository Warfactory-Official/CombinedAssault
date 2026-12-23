// Jacks rise to the load (model: tools/internal/model_rail.py, whose numbers these are). Blocks; a pose wants sixteenths.
var JACKS = [-5.75, -2.75, 2.75, 5.75];
var ENDS = [-4.25, 4.25];
var LONG_CENTRE = 2.85, END_CENTRE = 2.55, REST = 1.39;

function updateBones(context) {
    var builder = createPoseBuilder();
    for (var i = 0; i < 4; i++) {
        var end = i < 2 ? 0 : 1;
        var isLong = context.isStationLoaded("long_cradle", 0);
        var depth = isLong ? context.getRoundUnderside("long_cradle", 0, JACKS[i])
            : context.getRoundUnderside("end_cradles", end, JACKS[i] - ENDS[end]);
        var rise = depth > 0.15 ? ((isLong ? LONG_CENTRE : END_CENTRE) - depth - REST) * 16 : 0;
        builder.setTranslation("jack_" + i, 0, rise, 0);
        builder.setTranslation("jack_mid_" + i, 0, rise / 2, 0);
    }
    return builder;
}
