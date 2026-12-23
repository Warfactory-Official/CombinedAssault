// CH-47F (tools/internal/model_ch47.py).
var ROTOR_SPEED = 13.5; // degrees a second per percent of power: 225 rpm at full

// gun, what it fires through, its bearing at rest, how it is stowed while that is shut: muzzle up, clear of pane and ramp
var GUNS = [["door_gun_r", "gun_window_r", 90, -88], ["door_gun_l", "gun_window_l", -90, -88], ["ramp_gun", "cargo_doors", 180, -40]];

function gun(context, builder, info, dt) {
    var open = context.isPartOn(info[1]) ? 1 : 0;
    var ready = context.getFloat(info[0], open);
    ready += Math.max(-dt / 1.6, Math.min(dt / 1.6, open - ready));
    context.setFloat(info[0], ready);
    // out once the way is open, in before it shuts
    var out = Math.max(0, ready * 2 - 1);
    out = out * out * (3 - 2 * out);
    var turn = ((context.getPartYRot(info[0]) - info[2]) % 360 + 540) % 360 - 180;
    builder.setRotation(info[0], 0, -(info[2] + turn * out), 0);
    builder.setRotation(info[0] + "_up", info[3] + (context.getPartXRot(info[0]) - info[3]) * out, 0, 0);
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
    var power = context.getPower();
    var spin = (context.getFloat("rotor", 0) + power * ROTOR_SPEED * dt) % 360;
    if (power < 1) {
        spin += (120 - spin % 120) % 120 * Math.min(1, dt); // stops with a blade over the nose, none over the engines
    }
    context.setFloat("rotor", spin);
    var builder = createPoseBuilder();
    builder.setRotation("rotor", 0, spin, 0);
    builder.setRotation("rotor_aft", 0, -spin, 0);
    // blades sag in a curve at rest, straighten as they gather speed and cone upwards under load; a forward blade rides
    // up over the engines
    var speed = Math.min(power, 100) / 100;
    var cone = 0.9 - 3.7 * speed;
    var sag = 1.1 * (1 - speed) * (1 - speed);
    for (var b = 0; b < 3; b++) {
        var behind = Math.abs((spin + b * 120) % 360 - 180);
        var lift = 1 - Math.min(Math.max((behind - 16) / 34, 0), 1);
        bend(builder, "rotor_blade_" + b, Math.min(cone, cone + (-0.6 - cone) * lift), sag * (1 - lift));
        bend(builder, "rotor_aft_blade_" + b, cone, sag);
    }
    builder.setRotation("ramp", context.getPartXRot("ramp"), 0, 0);
    for (var i = 0; i < GUNS.length; i++) {
        gun(context, builder, GUNS[i], dt);
    }
    // troop seats fold up against the walls for a vehicle in the hold
    var fold = context.getFloat("fold", 0);
    fold += ((context.isHoldTaken() ? 1 : 0) - fold) * Math.min(1, dt * 3);
    context.setFloat("fold", fold);
    builder.setRotation("seats_l", 0, 0, -85 * fold);
    builder.setRotation("seats_r", 0, 0, 85 * fold);
    builder.setRotation("seats_l_legs", 0, 0, 80 * fold);
    builder.setRotation("seats_r_legs", 0, 0, -80 * fold);
    return builder;
}
