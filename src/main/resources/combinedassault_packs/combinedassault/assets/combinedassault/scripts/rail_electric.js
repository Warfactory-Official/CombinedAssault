// Single-arm pantograph (model: tools/internal/model_rail.py, whose numbers these are). Blocks; a pose wants sixteenths.
var PIVOT_Y = 4.08, PIVOT_Z = -2.6, LOWER = 1.5, UPPER = 1.6, HEAD_Z = 0.1, FOLDED = 0.12, RAISED = 1.32;

function kneeAngle(h) {
    var r = Math.sqrt(HEAD_Z * HEAD_Z + h * h);
    return Math.atan2(HEAD_Z, h) - Math.acos((LOWER * LOWER + r * r - UPPER * UPPER) / (2 * LOWER * r));
}

function swing(builder, bone, angle, restY, restZ, nowY, nowZ) {
    var c = Math.cos(angle), s = Math.sin(angle);
    builder.setBone(bone, angle * 180 / Math.PI, 0, 0,
        0, (nowY - (restY * c - restZ * s)) * 16, (nowZ - (restY * s + restZ * c)) * 16);
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var t = context.getCollectorRaised();
    var h = FOLDED + (RAISED - FOLDED) * t * t * (3 - 2 * t);
    var rest = kneeAngle(FOLDED), now = kneeAngle(h);
    var restY = LOWER * Math.cos(rest), restZ = LOWER * Math.sin(rest), y = LOWER * Math.cos(now), z = LOWER * Math.sin(now);
    swing(builder, "panto_lower", now - rest, PIVOT_Y, PIVOT_Z, PIVOT_Y, PIVOT_Z);
    swing(builder, "panto_upper", Math.atan2(HEAD_Z - z, h - y) - Math.atan2(HEAD_Z - restZ, FOLDED - restY),
        PIVOT_Y + restY, PIVOT_Z + restZ, PIVOT_Y + y, PIVOT_Z + z);
    builder.setTranslation("panto_head", 0, (h - FOLDED) * 16, 0);
    return builder;
}
