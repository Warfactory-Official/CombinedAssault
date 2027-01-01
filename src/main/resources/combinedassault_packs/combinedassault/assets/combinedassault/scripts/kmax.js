var ROTOR_SPEED = 15.6; // degrees a second per percent of power: 260 rpm at full

// degrees: root hinge, then every joint along the blade; + is down
function bend(builder, blade, root, joint) {
    builder.setRotation(blade, root, 0, 0);
    for (var i = 1; i < 5; i++) {
        builder.setRotation(blade + "_" + i, joint, 0, 0);
    }
}

function updateBones(context) {
    var dt = Math.min(context.frameSeconds(), 0.1);
    var target = context.getRotorLift() > 0 ? Math.min(context.getPower(), 100) : 0;
    var rate = context.getFloat("rotor_rate", 0);
    rate += Math.max(-40 * dt, Math.min(40 * dt, target - rate));
    context.setFloat("rotor_rate", rate);
    var spin = (context.getFloat("rotor", 0) + rate * ROTOR_SPEED * dt) % 180;
    if (rate < 1) {
        spin += (180 - spin) % 180 * Math.min(1, dt); // left rotor fore and aft, right one across
    }
    context.setFloat("rotor", spin);
    var builder = createPoseBuilder();
    // geared together: one angle
    builder.setRotation("rotor_l", 0, -spin, 0);
    builder.setRotation("rotor_r", 0, spin, 0);
    // both cone alike: blades pass over the other hub
    var still = (1 - rate / 100) * (1 - rate / 100);
    for (var b = 0; b < 2; b++) {
        bend(builder, "rotor_l_blade_" + b, 0.4 * still - 1.6 * rate / 100, 0.8 * still);
        bend(builder, "rotor_r_blade_" + b, 0.4 * still - 1.6 * rate / 100, 0.8 * still);
    }
    builder.setRotation("ball_yaw", 0, -context.getPartYRot("sighting_system"), 0);
    builder.setRotation("ball", context.getPartXRot("sighting_system"), 0, 0);
    return builder;
}
