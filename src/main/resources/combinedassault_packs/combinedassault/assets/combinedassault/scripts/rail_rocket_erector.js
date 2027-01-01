// Boom, rams, feet and clamps from the boom angle; bogie yaw. Blocks; a pose translation is in sixteenths.
var EYE_Y = 0.40000, EYE_Z = -10.00000, BASE_Y = -0.35000, BASE_Z = -3.00000;     // ram eye and trunnion from the hinge, boom lying
var REST = 7.04006, ALONG_Y = 0.106533, ALONG_Z = -0.994309;                 // ram length and direction, lying
var JAW_OPEN = 35.0, JAW_FROM = 78.0, JAW_TO = 80.0, FEET_DOWN = 5.0, FOOT_TRAVEL = 0.860;

function clamp01(v) {
    return Math.max(0, Math.min(1, v));
}

function updateBones(context) {
    var builder = createPoseBuilder();
    for (var i = 0; i < 2; i++) {
        builder.setBone("bogie_" + i, 0, -context.getBogieTurned(i), 0, 0, 0, 0);
    }
    var deg = context.getBoomAngle(), a = deg * Math.PI / 180;
    builder.setBone("boom", deg, 0, 0, 0, 0, 0);

    var y = EYE_Y * Math.cos(a) - EYE_Z * Math.sin(a) - BASE_Y;
    var z = EYE_Y * Math.sin(a) + EYE_Z * Math.cos(a) - BASE_Z;
    var turn = (Math.atan2(y, -z) - Math.atan2(ALONG_Y, -ALONG_Z)) * 180 / Math.PI;
    var out = (Math.sqrt(y * y + z * z) - REST) * 16;
    var open = JAW_OPEN * Math.max(context.getBoomJaws(), clamp01((deg - JAW_FROM) / (JAW_TO - JAW_FROM)));
    var sides = ["l", "r"];
    for (var s = 0; s < 2; s++) {
        builder.setBone("ram_" + sides[s], turn, 0, 0, 0, 0, 0);
        builder.setTranslation("ram_rod_" + sides[s], 0, ALONG_Y * out, ALONG_Z * out);
        for (var k = 0; k < 2; k++) {
            builder.setBone("clamp_" + k + "_" + sides[s], 0, 0, s == 0 ? -open : open, 0, 0, 0);
        }
    }
    var down = -FOOT_TRAVEL * 16 * clamp01(deg / FEET_DOWN);
    for (var f = 0; f < 4; f++) {
        builder.setTranslation("foot_" + f, 0, down, 0);
    }
    return builder;
}
