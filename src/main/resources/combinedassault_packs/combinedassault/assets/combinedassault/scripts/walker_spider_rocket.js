// Lifting rams and tube covers. Blocks; a pose wants sixteenths.
var RAM_FOOT = [-0.18, 1.25];   // up, along: from the cradle's hinge
var RAM_HEAD = [0.02, 0.75];

function rams(context, builder) {
    var up = -context.getPartXRot("turret") * Math.PI / 180;
    var restUp = RAM_HEAD[0] - RAM_FOOT[0], restAlong = RAM_HEAD[1] - RAM_FOOT[1];
    var rest = Math.sqrt(restUp * restUp + restAlong * restAlong);
    var headUp = RAM_HEAD[0] * Math.cos(up) + RAM_HEAD[1] * Math.sin(up) - RAM_FOOT[0];
    var headAlong = RAM_HEAD[1] * Math.cos(up) - RAM_HEAD[0] * Math.sin(up) - RAM_FOOT[1];
    var run = Math.max(Math.sqrt(headUp * headUp + headAlong * headAlong) - rest, 0) * 16;
    var turn = Math.atan2(headUp, headAlong) - Math.atan2(restUp, restAlong);
    if (turn > Math.PI) {
        turn -= 2 * Math.PI;
    } else if (turn < -Math.PI) {
        turn += 2 * Math.PI;
    }
    var sides = ["L", "R"];
    for (var i = 0; i < 2; i++) {
        builder.setRotation("RAM_" + sides[i], -turn * 180 / Math.PI, 0, 0);
        builder.setTranslation("RAM_" + sides[i] + "_MID", 0, restUp / rest * run / 2, restAlong / rest * run / 2);
        builder.setTranslation("RAM_" + sides[i] + "_ROD", 0, restUp / rest * run, restAlong / rest * run);
    }
}

function updateBones(context) {
    var builder = createPoseBuilder();
    rams(context, builder);
    var pods = [["pod_left", "COVER_L_"], ["pod_right", "COVER_R_"]];
    for (var i = 0; i < 2; i++) {
        var big = context.getStationRound(pods[i][0], 0).indexOf("atacms") >= 0;
        for (var tube = 0; tube < 6; tube++) {
            context.setBoneVisible(pods[i][1] + tube, context.isStationLoaded(pods[i][0], big ? 0 : tube));
        }
    }
    return builder;
}
