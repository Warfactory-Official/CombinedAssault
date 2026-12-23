// EMB4 w3 (tools/internal/stage_emb4_ce.py).
var ROTOR_SPEED = 12; // degrees a second per percent of power

function turned(context, name, rate, dt) {
    var angle = (context.getFloat(name, 0) + rate * dt) % 360;
    context.setFloat(name, angle);
    return angle;
}

// speed running up or down towards its target, in seconds from still to full
function eased(context, name, target, full, seconds, dt) {
    var step = full * dt / seconds;
    var rate = context.getFloat(name, 0);
    rate += Math.max(-step, Math.min(step, target - rate));
    context.setFloat(name, rate);
    return rate;
}

// degrees: root hinge, then every joint along the blade; + is down
function bend(builder, blade, root, joint) {
    builder.setRotation(blade, root, 0, 0);
    for (var i = 1; i < 5; i++) {
        builder.setRotation(blade + "_" + i, joint, 0, 0);
    }
}

function updateBones(context) {
    var dt = Math.min(context.frameSeconds(), 0.1);
    var power = Math.min(context.getPower(), 100);
    var rate = eased(context, "rotor_rate", context.getRotorLift() > 0 ? power : 0, 100, 2.5, dt);
    var spin = turned(context, "rotor", rate * ROTOR_SPEED, dt);
    var builder = createPoseBuilder();
    builder.setRotation("rotor", 0, spin, 0);
    // blades sag in a curve at rest and straighten as they gather speed
    var sag = (1 - rate / 100) * (1 - rate / 100);
    for (var b = 0; b < 4; b++) {
        bend(builder, "rotor_blade_" + b, 0.6 * sag, sag);
    }
    builder.setRotation("tail_rotor", spin * 5, 0, 0);
    builder.setRotation("sight", 0, -context.getPartYRot("sighting_system"), 0);
    builder.setRotation("sight_up", context.getPartXRot("sighting_system"), 0, 0);
    var guns = ["nose_gun", "door_gun"];
    for (var i = 0; i < 2; i++) {
        builder.setRotation(guns[i], 0, -context.getPartYRot(guns[i]), 0);
        builder.setRotation(guns[i] + "_up", context.getPartXRot(guns[i]), 0, 0);
    }
    return builder;
}
