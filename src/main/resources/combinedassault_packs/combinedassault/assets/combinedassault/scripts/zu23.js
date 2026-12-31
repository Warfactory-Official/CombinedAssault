// Handwheels turn GEAR times as far as the guns.
var GEAR = 4;
function updateBones(context) {
    var builder = createPoseBuilder();
    var yaw = context.getPartYRot("gun"), pitch = context.getPartXRot("gun");
    builder.setRotation("traverse", 0, -yaw, 0);
    builder.setRotation("weapon", pitch, 0, 0);
    builder.setRotation("sight", pitch, 0, 0);
    builder.setRotation("link", -pitch, 0, 0);
    builder.setRotation("handwheel", 0, -yaw * GEAR, 0);
    builder.setRotation("crank", pitch * GEAR, 0, 0);
    return builder;
}
