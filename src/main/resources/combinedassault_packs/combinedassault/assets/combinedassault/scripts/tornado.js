var SIDES = ["l", "r"];

function updateBones(context) {
    var builder = createPoseBuilder();
    for (var i = 0; i < 2; i++) {
        var sweep = context.getPartYRot("wing_" + SIDES[i]);
        builder.setRotation("wing_" + SIDES[i], 0, -sweep, 0);
        builder.setRotation("pylon_" + SIDES[i] + "0", 0, sweep, 0);
        builder.setRotation("pylon_" + SIDES[i] + "1", 0, sweep, 0);
    }
    return builder;
}
