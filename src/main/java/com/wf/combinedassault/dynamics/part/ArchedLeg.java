package com.wf.combinedassault.dynamics.part;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Coxa, femur, tibia, metatarsus in one upright plane: metatarsus as plumb as reach allows, knees arched above. */
final class ArchedLeg extends LegBones {
    /** Coxa: share of the hip -> ankle elevation, radians above it, limits. */
    private static final float FOLLOW = 0.5f, LIFT = 0.4f, LOWEST = -0.6f, HIGHEST = 1;
    /** Plane's furthest turn from rest, radians; ankle nearer the hip than FADE blocks turns it less. */
    private static final float TURN = 0.6f, FADE = 4;
    /** Femur + tibia: straightest, most folded, share of their length. */
    private static final float STRAIGHT = 0.985f, FOLDED = 0.35f;

    private final Vector3f hip, out;
    private final float coxa, femur, tibia, metatarsus;
    private final Quaternionf[] rest;
    private final Vector3f heading = new Vector3f(), hinge = new Vector3f(), back = new Vector3f(), pole = new Vector3f(), way = new Vector3f();
    private final Matrix3f frame = new Matrix3f();

    ArchedLeg(String name, Vector3f[] joints, Quaternionf[] restRotation) {
        super(4);
        hip = new Vector3f(joints[0]);
        coxa = joints[0].distance(joints[1]);
        femur = joints[1].distance(joints[2]);
        tibia = joints[2].distance(joints[3]);
        metatarsus = joints[3].distance(joints[4]);
        out = joints[4].sub(hip, new Vector3f());
        out.y = 0;
        out.normalize();
        out.cross(0, 1, 0, hinge);
        rest = new Quaternionf[4];
        for (int i = 0; i < 4; i++) {
            joints[i + 1].sub(joints[i], way).normalize();
            if (Math.abs(way.dot(hinge)) > 1.0e-2f) {
                throw new IllegalStateException("leg " + name + ": rest pose out of its upright plane");
            }
            rest[i] = along(way, new Quaternionf()).conjugate().mul(restRotation[i]);
        }
    }

    @Override
    public void solve(Vector3f target, Vector3f up) {
        target.sub(hip, way);
        float elevation = (float) Math.asin(Math.clamp(way.y / way.length(), -1f, 1f));
        way.y = 0;
        head(way);
        heading.cross(0, 1, 0, hinge);
        float raise = Math.clamp(elevation * FOLLOW + LIFT, LOWEST, HIGHEST);
        joint[0].set(hip);
        joint[1].set(hip).fma(coxa * (float) Math.cos(raise), heading).add(0, coxa * (float) Math.sin(raise), 0);
        turn(0);

        joint[1].sub(target, back);
        float distance = back.length();
        back.div(distance);
        distance = Math.min(distance, (femur + tibia + metatarsus) * REACH);
        back.cross(hinge, pole).normalize();
        // plane through the ankle: heading is held near rest
        pole.cross(back, hinge);
        joint[4].set(joint[1]).fma(-distance, back);
        float furthest = atAnkle(distance, (femur + tibia) * STRAIGHT);
        float nearest = atAnkle(distance, Math.abs(femur - tibia) + FOLDED * (femur + tibia));
        float plumb = Math.clamp((float) Math.atan2(up.dot(pole), up.dot(back)), Math.min(nearest, furthest), furthest);
        joint[3].set(joint[4]).fma(metatarsus * (float) Math.cos(plumb), back).fma(metatarsus * (float) Math.sin(plumb), pole);

        joint[3].sub(joint[1], way);
        float span = way.length();
        way.div(span);
        span = Math.clamp(span, Math.abs(femur - tibia) + 1.0e-3f, (femur + tibia) * REACH);
        float along = (femur * femur - tibia * tibia + span * span) / (2 * span);
        hinge.cross(way, pole).normalize();
        joint[2].set(joint[1]).fma(along, way).fma((float) Math.sqrt(Math.max(0, femur * femur - along * along)), pole);
        for (int i = 1; i < 4; i++) {
            turn(i);
        }
    }

    private void turn(int bone) {
        joint[bone + 1].sub(joint[bone], way).normalize();
        along(way, rotation[bone]).mul(rest[bone]);
    }

    private void head(Vector3f flat) {
        heading.set(flat).fma(Math.max(0, FADE - flat.length()) + 0.01f, out).normalize();
        float turn = (float) Math.atan2(out.z * heading.x - out.x * heading.z, out.dot(heading));
        out.rotateY(Math.clamp(turn, -TURN, TURN), heading);
    }

    /** Between the metatarsus and the ankle -> coxa line that leaves {@code span} for femur + tibia. */
    private float atAnkle(float distance, float span) {
        return (float) Math.acos(Math.clamp((distance * distance + metatarsus * metatarsus - span * span) / (2 * distance * metatarsus), -1f, 1f));
    }

    private Quaternionf along(Vector3f bone, Quaternionf to) {
        frame.setColumn(0, bone).setColumn(1, hinge).setColumn(2, bone.cross(hinge, pole));
        return to.setFromNormalized(frame);
    }
}
