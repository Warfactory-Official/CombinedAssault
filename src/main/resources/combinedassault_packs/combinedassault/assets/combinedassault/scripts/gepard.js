// Search radar: 60 rpm with the engine running.
var RADAR_DEGREES = 360;   // per second

function updateBones(context) {
    var builder = createPoseBuilder();
    var angle = context.getFloat("radar", 0);
    if (context.getPower() > 0) {
        angle = (angle + context.frameSeconds() * RADAR_DEGREES) % 360;
        context.setFloat("radar", angle);
    }
    builder.setRotation("radar_search", 0, angle, 0);
    return builder;
}
