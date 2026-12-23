// AH-6M (tools/internal/model_ah6.py).
var ROTOR_SPEED = 14; // degrees a second per percent of power: slower than life, or six blades would seem to stand still
var TAIL_SPEED = 37;
var GUN_SPEED = 1500; // barrels, degrees a second while firing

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
    // a broken rotor runs down instead of stopping dead
    var rate = eased(context, "rotor_rate", context.getRotorLift() > 0 ? power : 0, 100, 2.5, dt);
    var tailRate = eased(context, "tail_rate", context.getRotorAntiTorque() > 0 ? power : 0, 100, 1.5, dt);
    var spin = turned(context, "rotor", rate * ROTOR_SPEED, dt);
    if (rate < 1) {
        spin = (spin + (60 - spin % 60) % 60 * Math.min(1, dt)) % 360; // comes to rest with a blade over the nose
        context.setFloat("rotor", spin);
    }
    var builder = createPoseBuilder();
    builder.setRotation("rotor", 0, spin, 0);
    builder.setRotation("tail_rotor", turned(context, "tail_rotor", tailRate * TAIL_SPEED, dt), 0, 0);
    // blades sag in a curve at rest, straighten as they gather speed and cone upwards under load
    var speed = rate / 100;
    var sag = (1 - speed) * (1 - speed);
    var cone = 0.6 * sag - 2.6 * speed * speed * context.getCollectivePitch() / 100;
    for (var b = 0; b < 6; b++) {
        bend(builder, "rotor_blade_" + b, cone, sag);
    }
    var firing = context.getWeaponShotSeconds("sighting_system", 0) < 0.15;
    var gun = turned(context, "gun", eased(context, "gun_rate", firing ? GUN_SPEED : 0, GUN_SPEED, firing ? 0.15 : 0.9, dt), dt);
    builder.setRotation("gun_spin_l", 0, 0, gun);
    builder.setRotation("gun_spin_r", 0, 0, -gun);
    return builder;
}
