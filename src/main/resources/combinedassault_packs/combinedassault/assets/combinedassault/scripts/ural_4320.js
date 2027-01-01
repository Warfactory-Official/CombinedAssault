function updateBones(context) {
    context.setBoneVisible("bows", !context.isPartOn("bows"));
    return createPoseBuilder();
}
