// Handwheels turn GEAR times as far as the gun.
var GEAR = 4;
function updateBones(context) {
    var builder = createPoseBuilder();
    var yaw = context.getPartYRot("gun"), pitch = context.getPartXRot("gun");
    builder.setRotation("traverse", 0, -yaw, 0);
    builder.setRotation("weapon", pitch, 0, 0);
    builder.setRotation("handwheel_traverse", 0, 0, yaw * GEAR);
    builder.setRotation("handwheel_elevation", 0, 0, pitch * GEAR);
    return builder;
}
