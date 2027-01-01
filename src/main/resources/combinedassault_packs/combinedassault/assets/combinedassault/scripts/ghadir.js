var SCREW = 26;   // degrees a tick at full; five blades: over 36 a frame at 30 fps reads as turning backwards
var RUDDER = 30;
var WHEEL = 40;   // both hands stay on the rim
var LEVER = 24;

function updateBones(context) {
    var builder = createPoseBuilder();
    var rudder = context.getRudder();
    builder.setRotation("screw", 0, 0, (context.getShaft() * SCREW) % 360);
    builder.setRotation("rudder_u", 0, rudder * RUDDER, 0);
    builder.setRotation("rudder_d", 0, rudder * RUDDER, 0);
    builder.setRotation("wheel", 0, 0, -rudder * WHEEL);
    builder.setRotation("lever", context.getThrottle() * LEVER, 0, 0);
    return builder;
}
