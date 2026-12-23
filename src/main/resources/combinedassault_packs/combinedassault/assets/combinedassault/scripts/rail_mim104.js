// Launcher off mim104.js: mast, lifting rams, tube covers. Distances in blocks; a pose wants them in sixteenths.
var RAM_FOOT = [-0.22, 1.25];   // up, along: from the launcher's hinge
var RAM_HEAD = [-0.07, 2.60];
var SECTIONS = [2.5, 2.2];  // run of the mast's two upper sections

function clamp(value, low, high) {
    return Math.max(low, Math.min(high, value));
}

function smooth(t) {
    return t * t * (3 - 2 * t);
}

function eased(context, name, target, step) {
    var value = context.getFloat(name, target);
    value += clamp(target - value, -step, step);
    context.setFloat(name, value);
    return value;
}

function rams(context, builder) {
    var up = -context.getPartXRot("launcher") * Math.PI / 180;
    var restUp = RAM_HEAD[0] - RAM_FOOT[0], restAlong = RAM_HEAD[1] - RAM_FOOT[1];
    var rest = Math.sqrt(restUp * restUp + restAlong * restAlong);
    var headUp = RAM_HEAD[0] * Math.cos(up) + RAM_HEAD[1] * Math.sin(up) - RAM_FOOT[0];
    var headAlong = RAM_HEAD[1] * Math.cos(up) - RAM_HEAD[0] * Math.sin(up) - RAM_FOOT[1];
    var run = Math.max(Math.sqrt(headUp * headUp + headAlong * headAlong) - rest, 0) * 16;
    var turn = (Math.atan2(headUp, headAlong) - Math.atan2(restUp, restAlong)) * 180 / Math.PI;
    var sides = ["L", "R"];
    for (var i = 0; i < 2; i++) {
        builder.setRotation("RAM_" + sides[i], -turn, 0, 0);
        builder.setTranslation("RAM_" + sides[i] + "_MID", 0, restUp / rest * run / 2, restAlong / rest * run / 2);
        builder.setTranslation("RAM_" + sides[i] + "_ROD", 0, restUp / rest * run, restAlong / rest * run);
    }
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var now = context.tickCount() + context.getPartialTick();
    var passed = clamp(now - context.getFloat("rig_time", now), 0, 4);
    context.setFloat("rig_time", now);

    // 8 blocks up; the overhead wire hangs at 5.9
    var mast = eased(context, "mast", context.getSpeed() < 0.01 && !context.isUnderWire() && context.getPartXRot("launcher") < -5 ? 1 : 0, passed / 90);
    builder.setRotation("MAST", -90 * smooth(clamp(mast / 0.45, 0, 1)), 0, 0);
    builder.setTranslation("MAST_2", 0, 0, SECTIONS[0] * smooth(clamp((mast - 0.4) / 0.35, 0, 1)) * 16);
    builder.setTranslation("MAST_3", 0, 0, SECTIONS[1] * smooth(clamp((mast - 0.7) / 0.3, 0, 1)) * 16);

    rams(context, builder);
    // a missile goes out through its cover: an empty tube stands open
    for (var tube = 0; tube < 4; tube++) {
        context.setBoneVisible("COVER_" + tube, context.isStationLoaded("canisters", tube));
    }
    return builder;
}
