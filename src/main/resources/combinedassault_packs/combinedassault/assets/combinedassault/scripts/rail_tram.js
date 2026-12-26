// Hanging bogies and sliding doors (model: tools/internal/model_tram.py, whose numbers these are). Blocks; a pose wants sixteenths.
var PIVOT = -0.45, SLIDE = 1.5;

function updateBones(context) {
    var builder = createPoseBuilder();
    // The car swings about its pins, the bogies stay upright in the girder.
    var roll = context.getRoll(), r = roll * Math.PI / 180;
    for (var i = 0; i < 2; i++) {
        builder.setBone("bogie_" + i, 0, -context.getBogieTurned(i), -roll, -PIVOT * Math.sin(r) * 16, PIVOT * (1 - Math.cos(r)) * 16, 0);
    }
    var t = context.getDoorsOpened(), open = SLIDE * t * t * (3 - 2 * t) * 16;
    var sides = ["l", "r"];
    for (var k = 0; k < 2; k++) {
        builder.setTranslation("door_" + sides[k] + "f", 0, 0, open);
        builder.setTranslation("door_" + sides[k] + "b", 0, 0, -open);
    }
    return builder;
}
