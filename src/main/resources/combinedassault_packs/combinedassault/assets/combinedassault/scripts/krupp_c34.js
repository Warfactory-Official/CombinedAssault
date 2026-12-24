// "barrel" slides back RECOIL blocks on an ammo drop, runs out over RUN_OUT ticks: rotation, pivot SLIDE blocks below the bore.
// Handwheels turn GEAR times as far as the gun.
var RECOIL = 0.9, RUN_OUT = 12, SLIDE = 20, GEAR = 8;
function updateBones(context) {
    var builder = createPoseBuilder();
    var yaw = context.getPartYRot("gun"), pitch = context.getPartXRot("gun");
    builder.setRotation("mount", 0, -yaw, 0);
    builder.setRotation("cradle", pitch, 0, 0);
    builder.setRotation("handwheel_traverse", 0, 0, yaw * GEAR);
    builder.setRotation("handwheel_elevation", 0, 0, pitch * GEAR);
    var ammo = context.getWeaponRemainAmmo("gun", 0);
    var now = context.tickCount();
    if (ammo < context.getFloat("ammo", ammo)) {
        context.setFloat("fired", now);
    }
    context.setFloat("ammo", ammo);
    var back = RECOIL * Math.max(0, 1 - (now - context.getFloat("fired", -100)) / RUN_OUT);
    builder.setRotation("barrel", -back / SLIDE * 180 / Math.PI, 0, 0);
    return builder;
}
