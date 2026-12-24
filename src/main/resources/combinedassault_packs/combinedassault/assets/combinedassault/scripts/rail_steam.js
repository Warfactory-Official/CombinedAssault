// Wheels and rods (model: tools/internal/model_rail.py, whose numbers these are). Blocks; a pose wants sixteenths.
var WHEEL_R = 0.66, AXLES = [2.3, 0.77, -0.77, -2.3], CRANK = 0.3, MAIN_AXLE = 0.77, MAIN_ROD = 2.0, PONY_R = 0.42, PONIES = [4.75, -4.75];

function turn(builder, bone, angle, y, z) {
    var c = Math.cos(angle), s = Math.sin(angle);
    builder.setBone(bone, (angle * 180 / Math.PI) % 360, 0, 0, 0, (y - (y * c - z * s)) * 16, (z - (y * s + z * c)) * 16);
}

function crank(builder, side, rest, angle) {
    var y0 = CRANK * Math.cos(rest), z0 = CRANK * Math.sin(rest), y = CRANK * Math.cos(rest + angle), z = CRANK * Math.sin(rest + angle);
    builder.setTranslation("rod_" + side, 0, (y - y0) * 16, (z - z0) * 16);
    var reach0 = Math.sqrt(MAIN_ROD * MAIN_ROD - y0 * y0), reach = Math.sqrt(MAIN_ROD * MAIN_ROD - y * y);
    builder.setTranslation("cross_" + side, 0, 0, (z + reach - z0 - reach0) * 16);
    var lean = Math.asin(y / MAIN_ROD) - Math.asin(y0 / MAIN_ROD), c = Math.cos(lean), s = Math.sin(lean);
    var restY = WHEEL_R + y0, restZ = MAIN_AXLE + z0;
    builder.setBone("main_" + side, lean * 180 / Math.PI, 0, 0,
        0, (WHEEL_R + y - (restY * c - restZ * s)) * 16, (MAIN_AXLE + z - (restY * s + restZ * c)) * 16);
}

function updateBones(context) {
    var builder = createPoseBuilder();
    var rolled = context.getRolled(), angle = rolled / WHEEL_R;
    for (var i = 0; i < 4; i++) turn(builder, "driver_" + i, angle, WHEEL_R, AXLES[i]);
    for (var k = 0; k < 2; k++) turn(builder, "pony_" + k, rolled / PONY_R, PONY_R, PONIES[k]);
    crank(builder, "l", 0, angle);
    crank(builder, "r", Math.PI / 2, angle);
    builder.setRotation("lever_throttle", 0, 0, -10 + 26 * context.getLever("rail_throttle"));
    builder.setRotation("lever_brake", 0, 40 - 65 * context.getLever("rail_train_brake"), 0);
    return builder;
}
