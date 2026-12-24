package com.wf.combinedassault.render.gem.shard;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ShardContactsTest {

    private static final float GRAVITY = 0.05f;

    private static final class Piece {
        final Vector3f[] points;
        final ShardBody body;
        final Vector3f at = new Vector3f(), v = new Vector3f(), w = new Vector3f();
        final Quaternionf turn = new Quaternionf();
        final ShardContacts contacts = new ShardContacts();

        Piece(List<Vector3f> parts) {
            points = parts.toArray(Vector3f[]::new);
            float[] masses = new float[points.length], radii = new float[points.length];
            java.util.Arrays.fill(masses, 1);
            java.util.Arrays.fill(radii, 0.4f);
            body = new ShardBody(new Vector3f(), points, masses, radii, points.length);
        }

        /** Radians turned over {@code ticks}. */
        float run(int ticks) {
            float turned = 0;
            for (int t = 0; t < ticks; t++) {
                v.y -= GRAVITY;
                int steps = Math.max(1, (int) Math.ceil((v.length() + w.length() * 6) / 0.6f));
                for (int k = 0; k < steps; k++) {
                    body.move(at, turn, v, w, 1f / steps);
                    Vector3f[] feet = new Vector3f[points.length];
                    for (int i = 0; i < feet.length; i++) {
                        feet[i] = turn.transform(new Vector3f(points[i])).add(at);
                    }
                    if (contacts.find(feet, feet.length, at, v, w, p -> p.y < 0 ? 0 : Float.NEGATIVE_INFINITY) > 0) {
                        contacts.solve(body, at, turn, v, w, 1f / steps);
                    }
                }
                turned += w.length();
            }
            return turned;
        }

        float energy() {
            return v.lengthSquared() / 2 + GRAVITY * at.y;
        }
    }

    /** Fuselage along z, r = 1, with wings along x unless {@code bare}. */
    private static Piece airframe(boolean bare) {
        List<Vector3f> parts = new ArrayList<>();
        for (int z = -5; z <= 5; z++) {
            for (int k = 0; k < 8; k++) {
                parts.add(new Vector3f((float) Math.cos(k * Math.PI / 4), (float) Math.sin(k * Math.PI / 4), z));
            }
        }
        for (int x = 2; x <= 6 && !bare; x++) {
            for (int z = -1; z <= 1; z++) {
                parts.add(new Vector3f(x, 0, z));
                parts.add(new Vector3f(-x, 0, z));
            }
        }
        return new Piece(parts);
    }

    @Test
    void aWingedPieceStopsRollingAndLiesDown() {
        Piece piece = airframe(false);
        piece.at.set(0, 8, 0);
        piece.v.set(1.2f, -0.5f, 0.6f);
        piece.w.set(0.02f, 0.05f, -0.2f);
        float falling = piece.run(12), after = piece.run(300), end = piece.run(40);
        assertTrue(after < 2 * Math.PI, "turned " + after);
        assertTrue(end < 0.05f && piece.v.length() < 0.02f, "still moving " + end);
        assertTrue(piece.at.y < 1.6f, "height " + piece.at.y);
    }

    @Test
    void aBareFuselageStopsWithinAFewTurns() {
        Piece piece = airframe(true);
        piece.at.set(0, 3, 0);
        piece.v.set(1, -0.3f, 0);
        piece.w.set(0, 0, -0.2f);
        float turned = piece.run(200), end = piece.run(40);
        assertTrue(turned < 4 * Math.PI && end < 0.05f, turned + " " + end);
    }

    @Test
    void contactAddsNoEnergy() {
        Piece piece = airframe(false);
        piece.at.set(0, 6, 0);
        piece.turn.rotationZ(0.9f);
        piece.v.set(0.8f, -0.8f, 0);
        float start = piece.energy();
        float most = 0;
        for (int t = 0; t < 200; t++) {
            piece.run(1);
            most = Math.max(most, piece.energy());
        }
        assertTrue(most <= start * 1.02f, start + " -> " + most);
    }
}
