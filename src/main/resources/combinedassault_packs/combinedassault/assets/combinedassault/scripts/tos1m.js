// Pod rams (model: tools/internal/tos1m_outer.py, whose numbers these are): up, along from the trunnion, blocks.
var FOOT = [-0.480, 0.915];
var HEAD = [-0.240, 2.000];

function updateBones(context) {
    var builder = createPoseBuilder();
    var up = -context.getPartXRot("turret") * Math.PI / 180;
    var restUp = HEAD[0] - FOOT[0], restAlong = HEAD[1] - FOOT[1];
    var rest = Math.sqrt(restUp * restUp + restAlong * restAlong);
    var headUp = HEAD[0] * Math.cos(up) + HEAD[1] * Math.sin(up) - FOOT[0];
    var headAlong = HEAD[1] * Math.cos(up) - HEAD[0] * Math.sin(up) - FOOT[1];
    var run = (Math.sqrt(headUp * headUp + headAlong * headAlong) - rest) * 16;
    var turn = Math.atan2(headUp, headAlong) - Math.atan2(restUp, restAlong);
    var sides = ["ram_l", "ram_r"];
    for (var i = 0; i < 2; i++) {
        builder.setRotation(sides[i], -turn * 180 / Math.PI, 0, 0);
        builder.setTranslation(sides[i] + "_mid", 0, restUp / rest * run / 2, restAlong / rest * run / 2);
        builder.setTranslation(sides[i] + "_rod", 0, restUp / rest * run, restAlong / rest * run);
    }
    return builder;
}
