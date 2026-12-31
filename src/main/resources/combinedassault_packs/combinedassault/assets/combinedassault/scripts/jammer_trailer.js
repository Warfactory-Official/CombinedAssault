function updateBones(context) {
    var builder = createPoseBuilder();
    builder.setRotation("head", 0, -context.getPartYRot("jammer"), 0);
    builder.setRotation("array", context.getPartXRot("jammer"), 0, 0);
    return builder;
}
