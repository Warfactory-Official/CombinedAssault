// Racks empty from the top (model: tools/internal/model_rail_paint.py).
function updateBones(context) {
    var aboard = context.getDronesAboard();
    for (var i = 0; i < 4; i++) {
        context.setBoneVisible("drone_" + i, i < aboard);
    }
    return createPoseBuilder();
}
