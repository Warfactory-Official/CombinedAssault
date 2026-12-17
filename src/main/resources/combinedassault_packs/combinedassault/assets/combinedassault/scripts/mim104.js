// Patriot launcher: outriggers, antenna mast, lifting rams, tube covers (model: tools/internal/model_mim104.py, whose
// numbers these are). Distances in blocks; a pose wants them in sixteenths.
var ARM = 1.25;             // outrigger arm, pin to pin
var FOLD = 95;              // degrees from resting on the ground to upright
var LEG_BIND = 1.0;         // height of a landing leg's frame at no travel
var FOOT_UP = 0.42;         // the pad's own stroke, up and down from where it is modelled
var FOOT_DOWN = 0.20;
var PAD_TILT = -86;         // a folded pad lies against its leg, sole outward
var PAD_OUT = 0.085;
var RAM_FOOT = [-0.22, 1.25];   // up, along: from the launcher's hinge
var RAM_HEAD = [-0.07, 2.60];
var SECTIONS = [2.5, 2.2];  // run of the mast's two upper sections
var LEGS = [["FL", "landing_leg_l"], ["FR", "landing_leg_r"], ["RL", "landing_leg_rl"], ["RR", "landing_leg_rr"]];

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

function outrigger(context, builder, name, part, passed) {
    var down = eased(context, name, context.getLegDeploy(part), passed * 0.03);
    // the arm swings first, the pad runs out over the last third
    var swung = smooth(clamp(down / 0.75, 0, 1));
    var reach = smooth(clamp((down - 0.65) / 0.35, 0, 1));
    var ground = LEG_BIND + context.getLegTravel(part);         // the pad's height over the trailer's own ground line
    var pad = clamp(ground, -FOOT_DOWN, FOOT_UP);
    var lift = Math.asin(clamp((ground - pad) / ARM, -0.55, 0.9)) * 180 / Math.PI;
    var angle = FOLD * (1 - swung) + lift * reach;
    builder.setRotation("OUT_" + name + "_ARM", -angle, 0, 0);
    builder.setRotation("OUT_" + name + "_LINK", -angle, 0, 0);
    builder.setRotation("OUT_" + name + "_POST", angle, 0, 0);  // hung between the two, it stays upright
    builder.setTranslation("OUT_" + name + "_FOOT", 0, (FOOT_UP * (1 - reach) + pad * reach) * 16, 0);
    builder.setBone("OUT_" + name + "_PAD", PAD_TILT * (1 - swung), 0, 0, 0, 0, PAD_OUT * (1 - swung) * 16);
    return down;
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

    var down = 1;
    for (var i = 0; i < LEGS.length; i++) {
        down = Math.min(down, outrigger(context, builder, LEGS[i][0], LEGS[i][1], passed));
    }
    // the mast goes up once the trailer stands on its legs: first on end, then out
    var mast = eased(context, "mast", down > 0.95 ? 1 : 0, passed / 90);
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
